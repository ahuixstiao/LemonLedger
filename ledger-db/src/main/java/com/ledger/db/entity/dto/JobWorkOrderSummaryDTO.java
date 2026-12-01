package com.ledger.db.entity.dto;

import lombok.Data;

/**
 * 认领工单底部合计。
 *
 * <p>一道工序一件，压花与刮胶都要各领一遍，所以「已领」按两道里较少的那个算，
 * 与列表里每行的「剩余」口径保持一致；压花、刮胶各自领取的量另外给出来。</p>
 */
@Data
public class JobWorkOrderSummaryDTO {

    /**
     * 工单张数
     */
    private Integer orderCount;

    /**
     * 工单总数（件）
     */
    private Integer totalQuantity;

    /**
     * 压花领取总数（件）
     */
    private Integer totalEmboss;

    /**
     * 刮胶领取总数（件）
     */
    private Integer totalGlue;

    /**
     * 已领总数（件，两道工序都领过才算）
     */
    private Integer totalClaimed;

    /**
     * 剩余总数（件）
     */
    private Integer totalRemain;
}
