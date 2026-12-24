package com.ledger.db.entity.dto;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 工单补单/编辑前可复用的已有账单，自动账单与手工账单分别返回，不能静默混选。
 */
@Data
public class WorkOrderBillingOptionsDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 其他工单已生成、可共用的自动账单 */
    private List<WorkOrderBillingCandidateDTO> autoCandidates = new ArrayList<>();
    /** 同厂、同床、同款、同计费项、同日且尚未由工单生成的已登记手工账单 */
    private List<ManualBillCandidateDTO> manualCandidates = new ArrayList<>();
}
