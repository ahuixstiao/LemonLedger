package com.ledger.db.impl.job;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ledger.db.impl.job.JobServiceImpl;
import com.ledger.db.mapper.JobMapper;
import com.ledger.db.mapper.JobWorkOrderMapper;
import com.ledger.db.service.IBatchService;
import com.ledger.db.service.IEmployeeService;
import com.ledger.db.service.job.IJobPieceRateService;
import com.ledger.db.service.job.IJobWorkOrderService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;

/**
 * 工单总览数量排序参数的白名单与透传测试。
 */
@ExtendWith(MockitoExtension.class)
class JobServiceImplTest {

    @Mock
    private JobMapper jobMapper;
    @Mock
    private JobWorkOrderMapper jobWorkOrderMapper;
    @Mock
    private IEmployeeService employeeService;
    @Mock
    private IJobPieceRateService jobPieceRateService;
    @Mock
    private IJobWorkOrderService jobWorkOrderService;
    @Mock
    private IBatchService batchService;
    @InjectMocks
    private JobServiceImpl jobService;

    private void assertNormalized(String inputField, String inputOrder, String expectedField, String expectedOrder) {
        jobService.queryJobListByEmployeeIDAndDate(
                0, "2026-12-01", "2026-12-21", null, null, null, 2, 10, 0, inputField, inputOrder);
        ArgumentCaptor<String> fieldCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> orderCaptor = ArgumentCaptor.forClass(String.class);
        verify(jobMapper).selectJobListByCondition(
                any(Page.class), eq(0), eq("2026-12-01"), eq("2026-12-21"),
                isNull(), isNull(), isNull(), eq(0), fieldCaptor.capture(), orderCaptor.capture());
        if (expectedField == null) {
            assertNull(fieldCaptor.getValue());
        } else {
            assertEquals(expectedField, fieldCaptor.getValue());
        }
        if (expectedOrder == null) {
            assertNull(orderCaptor.getValue());
        } else {
            assertEquals(expectedOrder, orderCaptor.getValue());
        }
    }

    @Test
    void shouldKeepDefaultOrderWhenNoSortRequested() {
        assertNormalized(null, null, null, null);
    }

    @Test
    void shouldPassQuantityAscending() {
        assertNormalized("quantity", "asc", "quantity", "asc");
    }

    @Test
    void shouldPassQuantityDescending() {
        assertNormalized("quantity", "desc", "quantity", "desc");
    }

    @Test
    void shouldNormalizeCaseAndWhitespace() {
        assertNormalized(" Quantity ", " DESC ", "quantity", "desc");
    }

    @Test
    void shouldRejectUnknownSortFieldAndKeepDefaultOrder() {
        assertNormalized("salary desc; drop table job", "asc", null, null);
    }

    @Test
    void shouldRejectUnknownDirectionAndKeepDefaultOrder() {
        assertNormalized("quantity", "sideways", null, null);
    }
}
