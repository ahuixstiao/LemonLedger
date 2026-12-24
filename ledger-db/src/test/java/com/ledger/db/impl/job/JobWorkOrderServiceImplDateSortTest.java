package com.ledger.db.impl.job;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ledger.db.mapper.JobWorkOrderMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * 认领工单列表的日期排序只接受明确白名单，并原样透传给分页前的 SQL 排序。
 */
class JobWorkOrderServiceImplDateSortTest {

    private JobWorkOrderMapper mapper;
    private JobWorkOrderServiceImpl service;

    @BeforeEach
    void setUp() {
        mapper = mock(JobWorkOrderMapper.class);
        service = new JobWorkOrderServiceImpl(
                mapper, null, null, null, null, null, null, null, null);
    }

    private void assertNormalized(String inputField, String inputOrder, String expectedField, String expectedOrder) {
        service.queryWorkOrderListByCondition(
                0, null, null, null, "2026-12-01", "2026-12-24", 2, 10, 0, null, inputField, inputOrder);
        ArgumentCaptor<String> fieldCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> orderCaptor = ArgumentCaptor.forClass(String.class);
        verify(mapper).selectWorkOrderListByCondition(
                any(Page.class), eq(0), isNull(), isNull(), isNull(),
                eq("2026-12-01"), eq("2026-12-24"), eq(0), isNull(),
                fieldCaptor.capture(), orderCaptor.capture());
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
    void shouldPassDateAscending() {
        assertNormalized("createdDate", "asc", "createdDate", "asc");
    }

    @Test
    void shouldPassDateDescending() {
        assertNormalized("createdDate", "desc", "createdDate", "desc");
    }

    @Test
    void shouldNormalizeCaseAndWhitespace() {
        assertNormalized(" CreatedDate ", " DESC ", "createdDate", "desc");
    }

    @Test
    void shouldRejectUnknownSortFieldAndKeepDefaultOrder() {
        assertNormalized("created_date desc; drop table job_work_order", "asc", null, null);
    }

    @Test
    void shouldRejectUnknownDirectionAndKeepDefaultOrder() {
        assertNormalized("createdDate", "sideways", null, null);
    }

    @Test
    void shouldIgnoreSortRequestWithoutField() {
        assertNormalized("createdDate", null, null, null);
    }

    @Test
    void shouldIgnoreSortRequestWithoutOrder() {
        assertNormalized(null, "desc", null, null);
    }
}
