#!/usr/bin/env bash
# LemonLedger 数据库备份、隔离校验与受保护恢复脚本（在宿主机 git bash / WSL 上跑）
#
# 用法：
#   ./deploy/backup-mysql.sh
#       备份一次并按 BACKUP_KEEP 清理旧备份（默认保留 14 份，不清理恢复前保护快照）。
#   ./deploy/backup-mysql.sh --keep 30
#       备份一次，只保留最近 30 份日常备份。
#   ./deploy/backup-mysql.sh --verify <备份文件>
#       仅把备份恢复到隔离临时库，校验表数、关键表行数/金额并记录结果，不触碰 ledger。
#   ./deploy/backup-mysql.sh --verify-latest
#       对最新一份日常备份做隔离恢复演练并记录结果。
#   ./deploy/backup-mysql.sh --restore <备份文件> --confirm-restore
#       必须显式确认。先隔离验证 → 自动备份并校验当前库作恢复前快照 → 才覆盖 ledger；
#       正式恢复或恢复后校验失败时会尝试用恢复前快照回滚，并记录真实结果。
#
# 依赖：Docker Desktop 已启动，mysql_container 在运行；需 bash、docker、sha256sum。
# 备份文件：<repo>/backups/ledger-YYYYmmdd-HHMMSS.sql.gz
# 恢复前快照：<repo>/backups/ledger-YYYYmmdd-HHMMSS-pre-restore.sql.gz（保留，不自动清理）
# 状态记录：<repo>/backups/.recovery-state/*.properties，供管理端展示“备份新鲜/已验证可恢复”
# 日志：<repo>/backups/backup.log

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
BACKUP_DIR="${BACKUP_DIR:-$REPO_DIR/backups}"
CONTAINER="${MYSQL_CONTAINER:-mysql_container}"
DATABASE="${MYSQL_DATABASE:-ledger}"
KEEP="${BACKUP_KEEP:-14}"
LOG_FILE="$BACKUP_DIR/backup.log"
STATE_DIR="$BACKUP_DIR/.recovery-state"
ACTIVE_TMP_DB=""
CREATED_BACKUP_FILE=""
CREATED_BACKUP_SIZE=""
CREATED_BACKUP_TABLES=""
VERIFIED_TABLE_COUNT=""
VERIFIED_ROW_COUNTS=""
VERIFIED_BILL_SUM=""
CORE_TABLES="batch factory employee factory_bill factory_bill_settlement factory_bill_settlement_item factory_mold_fee factory_piece_rate factory_style job job_category job_mode job_piece_rate job_work_order sys_user"

mkdir -p "$BACKUP_DIR"

log() {
  local line
  line="$(date '+%Y-%m-%d %H:%M:%S') $*"
  echo "$line"
  echo "$line" >> "$LOG_FILE"
}

fail() {
  log "FAILED: $*"
  exit 1
}

now_text() {
  date '+%Y-%m-%d %H:%M:%S'
}

# 只记录单行、无换行的内部状态值，文件名取 basename，避免路径污染 properties。
state_value() {
  printf '%s' "$1" | tr '\r\n=' '   '
}

write_state() {
  local name="$1"
  shift
  mkdir -p "$STATE_DIR"
  local tmp="$STATE_DIR/.${name}.properties.tmp.$$"
  : > "$tmp"
  local line
  for line in "$@"; do
    printf '%s\n' "$line" >> "$tmp"
  done
  mv "$tmp" "$STATE_DIR/${name}.properties"
}

sha256_of() {
  sha256sum "$1" | awk '{print $1}'
}

require_container() {
  docker inspect "$CONTAINER" >/dev/null 2>&1 || fail "容器 $CONTAINER 不存在，先启动 docker compose"
  local running
  running="$(docker inspect -f '{{.State.Running}}' "$CONTAINER" 2>/dev/null || echo false)"
  [ "$running" = "true" ] || fail "容器 $CONTAINER 没在运行"
}

mysql_admin() {
  docker exec "$CONTAINER" sh -c \
    'exec mysql -uroot -p"$MYSQL_ROOT_PASSWORD" --default-character-set=utf8mb4 -N -B -e "$1"' sh "$1"
}

drop_temp_db() {
  [ -n "$ACTIVE_TMP_DB" ] || return 0
  local db="$ACTIVE_TMP_DB"
  ACTIVE_TMP_DB=""
  docker exec "$CONTAINER" sh -c \
    'exec mysql -uroot -p"$MYSQL_ROOT_PASSWORD" --default-character-set=utf8mb4 -e "$1"' sh "DROP DATABASE IF EXISTS \`$db\`;" >/dev/null 2>&1 || true
}

cleanup_on_exit() {
  drop_temp_db
}

trap cleanup_on_exit EXIT

# 创建一份完整 dump，完成 gzip 完整性与文件结构校验后原子落盘，并写 last-backup 状态。
# 参数可选 label（例如 pre-restore）；成功设置 CREATED_BACKUP_FILE/SIZE/TABLES。
create_backup() {
  local label="${1:-}"
  require_container
  local stamp tmp final size table_count sha
  stamp="$(date '+%Y%m%d-%H%M%S')"
  tmp="$BACKUP_DIR/.ledger-$stamp$$.sql.gz.part"
  if [ -n "$label" ]; then
    final="$BACKUP_DIR/ledger-$stamp-$label.sql.gz"
  else
    final="$BACKUP_DIR/ledger-$stamp.sql.gz"
  fi
  if [ -e "$final" ]; then
    fail "目标备份文件已存在，请稍后重试：$final"
  fi

  log "开始备份 $DATABASE（容器 $CONTAINER，类型 ${label:-routine}）"
  # --single-transaction 不锁表；--quick 不把整表读进内存。
  if ! docker exec "$CONTAINER" sh -c \
    'exec mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" \
       --single-transaction --quick --routines --triggers \
       --default-character-set=utf8mb4 '"$DATABASE"' | gzip -9' \
    > "$tmp"; then
    rm -f "$tmp"
    fail "mysqldump 执行失败"
  fi

  if ! docker exec -i "$CONTAINER" gzip -t < "$tmp" 2>/dev/null; then
    rm -f "$tmp"
    fail "备份文件损坏（gzip 校验失败）"
  fi
  size="$(wc -c < "$tmp" | tr -d ' ')"
  if [ "$size" -le 10240 ]; then
    rm -f "$tmp"
    fail "备份文件太小（${size} 字节），疑似失败"
  fi
  table_count="$(docker exec -i "$CONTAINER" sh -c 'gzip -dc | grep -c "^CREATE TABLE"' < "$tmp" || true)"
  if [ "${table_count:-0}" -le 0 ]; then
    rm -f "$tmp"
    fail "备份里没有建表语句，疑似失败"
  fi
  if ! docker exec -i "$CONTAINER" sh -c 'gzip -dc | tail -n 8 | grep -q "^-- Dump completed"' < "$tmp"; then
    rm -f "$tmp"
    fail "备份缺少 Dump completed 结束标记，疑似导出中断"
  fi

  mv "$tmp" "$final"
  sha="$(sha256_of "$final")"
  CREATED_BACKUP_FILE="$final"
  CREATED_BACKUP_SIZE="$size"
  CREATED_BACKUP_TABLES="$table_count"
  write_state last-backup \
    "fileName=$(state_value "$(basename "$final")")" \
    "sha256=$sha" \
    "at=$(now_text)" \
    "sizeBytes=$size" \
    "tableCount=$table_count" \
    "kind=${label:-routine}" \
    "ok=true"
  log "备份完成：$(basename "$final")（${size} 字节，${table_count} 张表，SHA-256 $sha）"
}

# 把指定归档恢复到刚建的隔离临时库并校验；无论成功失败都清理临时库。
# 该函数绝不连接或写入正式 DATABASE。成功设置 VERIFIED_*，失败记录 last-verified ok=false 并返回1。
verify_backup_in_temp_db() {
  local file="$1"
  local base expected_tables started finished tmp_db tables rows msg
  VERIFIED_TABLE_COUNT=""
  VERIFIED_ROW_COUNTS=""
  VERIFIED_BILL_SUM=""
  started="$(now_text)"
  if [ ! -f "$file" ] || [ ! -s "$file" ]; then
    write_state last-verified "fileName=$(state_value "$(basename "$file")")" "verifiedAt=$started" "ok=false" "message=备份文件不存在或为空"
    log "隔离校验失败：备份文件不存在或为空（$file）"
    return 1
  fi
  base="$(basename "$file")"
  require_container
  log "开始隔离校验 $base（仅恢复到临时库，不改正式库）"
  if ! docker exec -i "$CONTAINER" gzip -t < "$file" 2>/dev/null; then
    write_state last-verified "fileName=$(state_value "$base")" "verifiedAt=$started" "ok=false" "message=gzip 完整性校验失败"
    log "隔离校验失败：gzip 完整性校验失败（$base）"
    return 1
  fi
  expected_tables="$(docker exec -i "$CONTAINER" sh -c 'gzip -dc | grep -c "^CREATE TABLE"' < "$file" || true)"
  if [ "${expected_tables:-0}" -le 0 ]; then
    write_state last-verified "fileName=$(state_value "$base")" "verifiedAt=$started" "ok=false" "message=归档中没有建表语句"
    log "隔离校验失败：归档中没有建表语句（$base）"
    return 1
  fi
  if ! docker exec -i "$CONTAINER" sh -c 'gzip -dc | tail -n 8 | grep -q "^-- Dump completed"' < "$file"; then
    write_state last-verified "fileName=$(state_value "$base")" "verifiedAt=$started" "ok=false" "message=归档缺少 Dump completed 结束标记"
    log "隔离校验失败：归档缺少 Dump completed 结束标记（$base）"
    return 1
  fi

  tmp_db="${DATABASE}_verify_$(date '+%Y%m%d%H%M%S')_$$"
  ACTIVE_TMP_DB="$tmp_db"
  if ! mysql_admin "CREATE DATABASE \`$tmp_db\` CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;" >/dev/null; then
    ACTIVE_TMP_DB=""
    write_state last-verified "fileName=$(state_value "$base")" "verifiedAt=$started" "ok=false" "message=无法创建隔离临时库"
    log "隔离校验失败：无法创建隔离临时库"
    return 1
  fi
  log "隔离临时库已建立：$tmp_db，开始回放归档"
  if ! docker exec -i "$CONTAINER" sh -c \
    'gzip -dc | exec mysql -uroot -p"$MYSQL_ROOT_PASSWORD" --default-character-set=utf8mb4 '"$tmp_db" < "$file"; then
    drop_temp_db
    write_state last-verified "fileName=$(state_value "$base")" "verifiedAt=$started" "ok=false" "message=临时库回放归档失败"
    log "隔离校验失败：临时库回放归档失败（$base）"
    return 1
  fi

  tables="$(mysql_admin "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$tmp_db' AND table_type='BASE TABLE';" 2>/dev/null || true)"
  if [ "${tables:-0}" != "$expected_tables" ]; then
    drop_temp_db
    write_state last-verified "fileName=$(state_value "$base")" "verifiedAt=$started" "ok=false" "tableCount=${tables:-0}" "message=恢复后表数与归档不一致"
    log "隔离校验失败：归档建表 ${expected_tables} 张，临时库实际 ${tables:-0} 张（$base）"
    return 1
  fi

  local table count
  rows=""
  for table in $CORE_TABLES; do
    local exists
    exists="$(mysql_admin "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$tmp_db' AND table_name='$table';" 2>/dev/null || true)"
    if [ "${exists:-0}" != "1" ]; then
      drop_temp_db
      write_state last-verified "fileName=$(state_value "$base")" "verifiedAt=$started" "ok=false" "message=关键表 $table 缺失"
      log "隔离校验失败：关键表 $table 缺失（$base）"
      return 1
    fi
    if ! count="$(mysql_admin "SELECT COUNT(*) FROM \`$tmp_db\`.\`$table\`;" 2>/dev/null)"; then
      drop_temp_db
      write_state last-verified "fileName=$(state_value "$base")" "verifiedAt=$started" "ok=false" "message=关键表 $table 不可读"
      log "隔离校验失败：关键表 $table 不可读（$base）"
      return 1
    fi
    rows="${rows:+$rows,}$table:$count"
  done

  local bill_sum
  bill_sum="$(mysql_admin "SELECT COALESCE(CAST(SUM(bill) AS CHAR), '0.00') FROM \`$tmp_db\`.\`factory_bill\` WHERE flag=0;" 2>/dev/null || true)"
  if ! printf '%s' "$bill_sum" | grep -Eq '^-?[0-9]+(\.[0-9]+)?$'; then
    drop_temp_db
    write_state last-verified "fileName=$(state_value "$base")" "verifiedAt=$started" "ok=false" "message=账单金额汇总校验失败"
    log "隔离校验失败：账单金额汇总校验失败（$base）"
    return 1
  fi

  drop_temp_db
  finished="$(now_text)"
  VERIFIED_TABLE_COUNT="$tables"
  VERIFIED_ROW_COUNTS="$rows"
  VERIFIED_BILL_SUM="$bill_sum"
  local sha
  sha="$(sha256_of "$file")"
  write_state last-verified \
    "fileName=$(state_value "$base")" \
    "sha256=$sha" \
    "verifiedAt=$finished" \
    "ok=true" \
    "tableCount=$tables" \
    "rowCounts=$rows" \
    "billSum=$bill_sum" \
    "message=隔离恢复演练通过"
  log "隔离校验通过：$base（${tables} 张表；${rows}；有效账单金额合计 ¥${bill_sum}）"
  return 0
}

# 正式恢复时的回放；调用方已经完成显式确认、候选隔离验证和恢复前备份。
restore_live_file() {
  local file="$1"
  docker exec -i "$CONTAINER" sh -c \
    'gzip -dc | exec mysql -uroot -p"$MYSQL_ROOT_PASSWORD" --default-character-set=utf8mb4 '"$DATABASE" < "$file"
}

# 正式恢复后的快速校验：表数一致，关键行数与隔离校验结果一致。
verify_live_matches() {
  local expected_tables="$1" expected_rows="$2"
  local tables actual item table count expected
  tables="$(mysql_admin "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$DATABASE' AND table_type='BASE TABLE';" 2>/dev/null || true)"
  [ "${tables:-0}" = "$expected_tables" ] || return 1
  IFS=',' read -r -a actual <<< "$expected_rows"
  for item in "${actual[@]}"; do
    table="${item%%:*}"
    expected="${item##*:}"
    count="$(mysql_admin "SELECT COUNT(*) FROM \`$DATABASE\`.\`$table\`;" 2>/dev/null || true)"
    [ "${count:-x}" = "$expected" ] || return 1
  done
  return 0
}

# 读取正式库核心表当前行数，用于确认回滚后的数据确实回到恢复前基线。
live_row_counts() {
  local table count rows=""
  for table in $CORE_TABLES; do
    count="$(mysql_admin "SELECT COUNT(*) FROM \`$DATABASE\`.\`$table\`;" 2>/dev/null || true)"
    printf '%s' "$count" | grep -Eq '^[0-9]+$' || return 1
    rows="${rows:+$rows,}$table:$count"
  done
  printf '%s' "$rows"
}

protected_restore() {
  local file="$1"
  [ -f "$file" ] || fail "找不到备份文件：$file"
  if [ "${CONFIRM_RESTORE:-0}" != "1" ]; then
    fail "恢复被拒绝：该操作会覆盖正式库，必须同时显式传入 --confirm-restore"
  fi
  restore_started="$(now_text)"
  log "收到显式恢复确认，候选归档：$file"
  # 第一步只操作隔离临时库；校验不过不会动正式库，也不会先创建恢复前快照。
  if ! verify_backup_in_temp_db "$file"; then
    write_state last-restore \
      "fileName=$(state_value "$(basename "$file")")" \
      "startedAt=$restore_started" \
      "finishedAt=$(now_text)" \
      "ok=false" \
      "stage=隔离校验" \
      "message=候选备份未通过隔离校验，正式库未改动"
    fail "候选备份未通过隔离校验，恢复已中止，正式库未改动：$file"
  fi

  # 第二步为当前正式库保存一份独立、校验过的恢复前快照（永不计入日常清理）。
  local candidate_tables="$VERIFIED_TABLE_COUNT" candidate_rows="$VERIFIED_ROW_COUNTS" pre_file pre_base pre_tables pre_rows
  if ! create_backup pre-restore; then
    write_state last-restore \
      "fileName=$(state_value "$(basename "$file")")" \
      "startedAt=$restore_started" \
      "finishedAt=$(now_text)" \
      "ok=false" \
      "stage=恢复前快照" \
      "message=无法生成恢复前快照，正式库未改动"
    fail "恢复前快照生成失败，恢复已中止，正式库未改动"
  fi
  pre_file="$CREATED_BACKUP_FILE"
  pre_base="$(basename "$pre_file")"
  pre_tables="$(mysql_admin "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$DATABASE' AND table_type='BASE TABLE';" 2>/dev/null || true)"
  pre_rows="$(live_row_counts || true)"
  if [ -z "$pre_tables" ] || [ -z "$pre_rows" ]; then
    write_state last-restore \
      "fileName=$(state_value "$(basename "$file")")" \
      "startedAt=$restore_started" \
      "finishedAt=$(now_text)" \
      "ok=false" \
      "stage=恢复前基线核对" \
      "preRestoreFile=$(state_value "$pre_base")" \
      "message=无法读取恢复前基线，正式库未改动"
    fail "无法读取恢复前基线，已中止且未覆盖正式库；保护快照保留为 $pre_base"
  fi
  log "恢复前保护快照已落盘并校验：$pre_base（SHA-256 $(sha256_of "$pre_file")，${pre_tables} 张表）；开始覆盖正式库 $DATABASE"

  # 第三步才覆盖正式库；任何回放失败或恢复后数据不一致都尝试自动回滚。
  local failure_stage="" rollback_ok="false"
  if ! restore_live_file "$file"; then
    failure_stage="正式库回放"
  elif ! verify_live_matches "$candidate_tables" "$candidate_rows"; then
    failure_stage="恢复后一致性校验"
  fi
  if [ -z "$failure_stage" ]; then
    write_state last-restore \
      "fileName=$(state_value "$(basename "$file")")" \
      "startedAt=$restore_started" \
      "finishedAt=$(now_text)" \
      "ok=true" \
      "preRestoreFile=$(state_value "$pre_base")" \
      "preRestoreSha256=$(sha256_of "$pre_file")" \
      "tableCount=$candidate_tables" \
      "rowCounts=$candidate_rows" \
      "rollbackOk=not-needed" \
      "message=恢复成功，已通过恢复后一致性校验"
    log "恢复成功：$file（${candidate_tables} 张表；恢复前快照保留为 $pre_base）"
    return 0
  fi

  log "ERROR: 恢复在「$failure_stage」阶段失败，尝试用恢复前快照 $pre_base 自动回滚"
  if restore_live_file "$pre_file" && verify_live_matches "$pre_tables" "$pre_rows"; then
    rollback_ok="true"
  fi
  local msg
  if [ "$rollback_ok" = "true" ]; then
    msg="${failure_stage}失败，已自动回滚到恢复前快照"
    log "ERROR: $msg；正式库已回到恢复前状态，请检查原因后重试"
  else
    msg="${failure_stage}失败，自动回滚未确认成功，请立即使用 $pre_base 人工恢复"
    log "ERROR: $msg；恢复前快照 SHA-256 $(sha256_of "$pre_file")"
  fi
  write_state last-restore \
    "fileName=$(state_value "$(basename "$file")")" \
    "startedAt=$restore_started" \
    "finishedAt=$(now_text)" \
    "ok=false" \
    "stage=$(state_value "$failure_stage")" \
    "preRestoreFile=$(state_value "$pre_base")" \
    "preRestoreSha256=$(sha256_of "$pre_file")" \
    "rollbackOk=$rollback_ok" \
    "message=$(state_value "$msg")"
  return 1
}

# ---- 参数 ----
RESTORE_FILE=""
CONFIRM_RESTORE="0"
VERIFY_FILE=""
while [ $# -gt 0 ]; do
  case "$1" in
    --keep)
      [ $# -ge 2 ] || fail "--keep 缺少保留数量"
      KEEP="$2"
      shift 2
      ;;
    --restore)
      [ $# -ge 2 ] || fail "--restore 缺少备份文件路径"
      RESTORE_FILE="$2"
      shift 2
      ;;
    --confirm-restore) CONFIRM_RESTORE="1"; shift ;;
    --verify)
      [ $# -ge 2 ] || fail "--verify 缺少备份文件路径"
      VERIFY_FILE="$2"
      shift 2
      ;;
    --verify-latest) VERIFY_FILE="__LATEST__"; shift ;;
    -h|--help) sed -n '2,25p' "$0"; exit 0 ;;
    *) fail "未知参数：$1" ;;
  esac
done

if [ -n "$RESTORE_FILE" ]; then
  protected_restore "$RESTORE_FILE"
  exit 0
fi
[ "$CONFIRM_RESTORE" = "1" ] && fail "--confirm-restore 只能与 --restore <文件> 一起使用"

if [ -n "$VERIFY_FILE" ]; then
  if [ "$VERIFY_FILE" = "__LATEST__" ]; then
    VERIFY_FILE="$(ls -1t "$BACKUP_DIR"/ledger-*.sql.gz 2>/dev/null | grep -v -- '-pre-restore\.sql\.gz$' | head -n 1 || true)"
    [ -n "$VERIFY_FILE" ] || fail "备份目录里没有可演练的日常备份"
  fi
  if ! verify_backup_in_temp_db "$VERIFY_FILE"; then
    fail "隔离恢复演练失败：$VERIFY_FILE"
  fi
  exit 0
fi

# ---- 日常备份 ----
create_backup

# ---- 清理旧日常备份（恢复前保护快照不计入、不清理） ----
COUNT=0
while IFS= read -r old; do
  [ -n "$old" ] || continue
  rm -f "$old"
  COUNT=$((COUNT + 1))
done < <(ls -1t "$BACKUP_DIR"/ledger-*.sql.gz 2>/dev/null | grep -v -- '-pre-restore\.sql\.gz$' | tail -n +$((KEEP + 1)) || true)
[ "$COUNT" -gt 0 ] && log "清理旧备份 $COUNT 个（保留最近 $KEEP 份日常备份；恢复前保护快照不计入）"

log "全部完成；日常备份不等同于恢复演练，可用 --verify-latest 记录可恢复性验证"
