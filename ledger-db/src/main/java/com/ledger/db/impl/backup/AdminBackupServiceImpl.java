package com.ledger.db.impl.backup;

import com.ledger.common.result.Result;
import com.ledger.db.entity.dto.BackupFileDTO;
import com.ledger.db.service.backup.IAdminBackupService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * 读取备份目录，把文件列表和“最近一次备份”状态返回给后台页面。
 * <p>
 * 真正的备份动作在宿主机上由 deploy/backup-mysql.sh（+ Windows 计划任务）完成，
 * 容器里只挂了这个目录的只读视图，不做任何写操作。
 */
@Service
@RequiredArgsConstructor(onConstructor_ = {@Autowired})
public class AdminBackupServiceImpl implements IAdminBackupService {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 超过这个小时数没新备份就提示“该检查计划任务了” */
    private static final long STALE_HOURS = 36L;

    /** 恢复脚本写入的验证/恢复状态目录（只读挂载，页面只读取不修改） */
    private static final String RECOVERY_STATE_DIR = ".recovery-state";

    @Value("${ledger.backup.dir:/backups}")
    private String backupDir;

    /** 扫描备份目录，汇总备份文件列表、总体积以及最近一次备份是否已过期。 */
    @Override
    public Result<Object> queryBackupList() {
        File dir = new File(backupDir);

        List<BackupFileDTO> files = new ArrayList<>();
        if (dir.isDirectory()) {
            File[] list = dir.listFiles((d, name) -> name.startsWith("ledger-") && name.endsWith(".sql.gz"));
            if (list != null) {
                Arrays.sort(list, Comparator.comparingLong(File::lastModified).reversed());
                for (File file : list) {
                    files.add(toDTO(file));
                }
            }
        }

        BackupFileDTO latest = files.isEmpty() ? null : files.get(0);
        long totalBytes = 0L;
        for (BackupFileDTO file : files) {
            totalBytes += file.getSizeBytes() == null ? 0L : file.getSizeBytes();
        }

        Properties lastVerified = readState("last-verified");
        Properties lastRestore = readState("last-restore");
        for (BackupFileDTO file : files) {
            applyVerification(file, new File(dir, file.getFileName()), lastVerified);
        }

        boolean fresh = latest != null && !isStale(latest);
        boolean latestVerified = latest != null && Boolean.TRUE.equals(latest.getVerified());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("dir", backupDir);
        data.put("files", files);
        data.put("fileCount", files.size());
        data.put("totalBytes", totalBytes);
        data.put("totalSizeText", readableSize(totalBytes));
        data.put("latest", latest);
        data.put("stale", !fresh);
        data.put("staleHours", STALE_HOURS);
        data.put("fresh", fresh);
        data.put("latestVerified", latestVerified);
        data.put("recoveryStateText", recoveryStateText(latest, fresh, lastVerified));
        data.put("lastVerified", stateMap(lastVerified));
        data.put("lastRestore", stateMap(lastRestore));
        return Result.ok(data);
    }

    private boolean isStale(BackupFileDTO file) {
        return file == null || file.getAgeHours() == null || file.getAgeHours() > STALE_HOURS;
    }

    /**
     * 只有文件名、SHA-256 都与隔离回放记录一致且状态为成功，才标注“已验证可恢复”。
     * 日常 gzip 校验/新鲜度与真正的恢复演练是两件事，不能把“刚备份”当成“已验证”。
     */
    private void applyVerification(BackupFileDTO dto, File file, Properties state) {
        dto.setVerified(false);
        dto.setVerificationStatus("尚未验证（仅确认备份新鲜）");
        if (state.isEmpty() || !dto.getFileName().equals(state.getProperty("fileName"))) {
            return;
        }
        dto.setVerifiedAt(state.getProperty("verifiedAt"));
        if (!"true".equals(state.getProperty("ok"))) {
            dto.setVerificationStatus("恢复演练失败");
            return;
        }
        String recordedSha = state.getProperty("sha256");
        if (recordedSha != null && recordedSha.equalsIgnoreCase(sha256(file))) {
            dto.setVerified(true);
            dto.setVerificationStatus("已验证可恢复");
        } else {
            dto.setVerificationStatus("验证记录与文件不匹配，请重新演练");
        }
    }

    private String recoveryStateText(BackupFileDTO latest, boolean fresh,
                                      Properties lastVerified) {
        if (latest == null) {
            return "还没有备份，无法评估可恢复性";
        }
        if (Boolean.TRUE.equals(latest.getVerified())) {
            return "最近备份已通过隔离恢复演练，可恢复";
        }
        if (!fresh) {
            return "最近备份已超过 " + STALE_HOURS + " 小时，且尚未通过恢复演练";
        }
        if ("true".equals(lastVerified.getProperty("ok"))) {
            return "备份是新的，但最近一次恢复演练针对的是 "
                    + lastVerified.getProperty("fileName", "历史文件") + "，最新备份尚未验证";
        }
        if (!lastVerified.isEmpty()) {
            return "备份是新的，但最近一次恢复演练失败；当前仅能确认文件新鲜";
        }
        return "备份是新的，但尚未做过隔离恢复演练；仅确认文件新鲜，不等于已验证可恢复";
    }

    private Properties readState(String name) {
        Properties properties = new Properties();
        File file = new File(new File(backupDir, RECOVERY_STATE_DIR), name + ".properties");
        if (!file.isFile() || !file.canRead()) {
            return properties;
        }
        try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException | IllegalArgumentException exception) {
            properties.clear();
        }
        return properties;
    }

    private Map<String, String> stateMap(Properties properties) {
        Map<String, String> map = new LinkedHashMap<>();
        properties.stringPropertyNames().stream().sorted()
                .forEach(key -> map.put(key, properties.getProperty(key)));
        return map;
    }

    private String sha256(File file) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (java.io.InputStream input = Files.newInputStream(file.toPath())) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
            }
            StringBuilder hex = new StringBuilder();
            for (byte b : digest.digest()) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception exception) {
            return "";
        }
    }

    /** 把备份文件转成页面展示对象，附带大小文本、创建时间和距今小时数。 */
    private BackupFileDTO toDTO(File file) {
        BackupFileDTO dto = new BackupFileDTO();
        dto.setFileName(file.getName());
        dto.setSizeBytes(file.length());
        dto.setSizeText(readableSize(file.length()));
        LocalDateTime created = LocalDateTime.ofInstant(Instant.ofEpochMilli(file.lastModified()), ZoneId.systemDefault());
        dto.setCreatedAt(created.format(TIME_FORMATTER));
        long hours = Duration.between(created, LocalDateTime.now()).toHours();
        dto.setAgeHours(hours);
        return dto;
    }

    /** 把字节数格式化成 B、KB 或 MB 的易读文本。 */
    private String readableSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        }
        return String.format("%.1f MB", bytes / 1024.0 / 1024.0);
    }
}
