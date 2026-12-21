package com.ledger.db.util;

import com.ledger.db.entity.FactoryBillSettlementItem;

import java.util.Comparator;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 货款结算明细的展示顺序：先按费用日期升序，再按床号自然升序。
 *
 * <p>床号里的数字按数值比较，避免字典序把 10 排在 2 前面；带范围或并列的床号
 * （如 10、12、114-116）按开头的床号归位，相同时再按原文及快照顺序排列。
 * 模具费没有床号，在同一天的数字床号之后展示；缺少日期的历史明细放在最后。</p>
 */
public final class SettlementItemDisplayOrder {

    private static final Pattern LEADING_BED_NUMBER = Pattern.compile("^\\s*(\\d+)");

    public static final Comparator<FactoryBillSettlementItem> COMPARATOR = Comparator
            .comparing(FactoryBillSettlementItem::getItemDate, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparingLong(item -> leadingBedNumber(item.getNumber()))
            .thenComparing(item -> Objects.toString(item.getNumber(), ""), Comparator.naturalOrder())
            .thenComparing(item -> Objects.requireNonNullElse(item.getId(), Integer.MAX_VALUE));

    private SettlementItemDisplayOrder() {
    }

    /** 取床号开头的数字作为主排序键；无数字（如“模具费”）排在同日数字床号之后。 */
    private static long leadingBedNumber(String number) {
        if (number == null) {
            return Long.MAX_VALUE;
        }
        Matcher matcher = LEADING_BED_NUMBER.matcher(number);
        if (!matcher.find()) {
            return Long.MAX_VALUE;
        }
        try {
            return Long.parseLong(matcher.group(1));
        } catch (NumberFormatException ignored) {
            return Long.MAX_VALUE;
        }
    }
}
