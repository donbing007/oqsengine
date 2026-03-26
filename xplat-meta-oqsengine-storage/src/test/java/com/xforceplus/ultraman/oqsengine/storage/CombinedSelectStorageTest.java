package com.xforceplus.ultraman.oqsengine.storage;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

import com.xforceplus.ultraman.oqsengine.pojo.define.OperationType;
import com.xforceplus.ultraman.oqsengine.pojo.dto.EntityRef;
import com.xforceplus.ultraman.oqsengine.pojo.dto.conditions.Conditions;
import com.xforceplus.ultraman.oqsengine.pojo.dto.entity.IEntityClass;
import com.xforceplus.ultraman.oqsengine.pojo.dto.entity.impl.EntityClass;
import com.xforceplus.ultraman.oqsengine.pojo.dto.entity.impl.EntityField;
import com.xforceplus.ultraman.oqsengine.pojo.dto.sort.Sort;
import com.xforceplus.ultraman.oqsengine.pojo.page.Page;
import com.xforceplus.ultraman.oqsengine.storage.pojo.select.SelectConfig;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * 联合查询实现测试.
 *
 * @author dongbin
 * @version 0.1 2022/9/27 09:57
 * @since 1.8
 */
public class CombinedSelectStorageTest {

    private static final IEntityClass mockEntityClass = EntityClass.Builder.anEntityClass()
        .withId(Long.MAX_VALUE)
        .withCode("mock")
        .build();

    /**
     * 测试检测通过.
     */
    @Test
    public void testCheckOk() throws Exception {
        Conditions conditions = Conditions.buildEmtpyConditions();
        Page page = new Page(1, 10);
        long minCommitId = 1000L;

        // 索引存储 - 先查询
        ConditionsSelectStorage syncedStorage = mock(ConditionsSelectStorage.class);
        when(syncedStorage.select(
            conditions,
            mockEntityClass,
            SelectConfig.Builder.anSelectConfig()
                .withCommitId(minCommitId)
                .withPage(new Page(1, page.getPageSize()))
                .withSort(Sort.buildAscSort(EntityField.ID_ENTITY_FIELD))
                .build()
        )).thenAnswer(invocation -> {
            SelectConfig config = invocation.getArgument(2, SelectConfig.class);
            // 已同步的数量查询总量是100.
            config.getPage().setTotalCount(100);

            return Arrays.asList(
                buildCreateRef(9),
                buildCreateRef(10),
                buildCreateRef(11),
                buildCreateRef(12),
                buildCreateRef(13),
                buildCreateRef(14),
                buildCreateRef(15),
                buildCreateRef(16),
                buildCreateRef(17),
                buildCreateRef(18));
        });

        // 主存储 - 后查询，带 queryTime
        // 保留所有操作类型（CREATE、UPDATE），只过滤DELETE
        ConditionsSelectStorage unSyncedStorage = mock(ConditionsSelectStorage.class);
        when(unSyncedStorage.select(any(), any(), any())).thenReturn(
            Arrays.asList(
                // 2个更新, 1个创建, 2个删除(代码层过滤DELETE)
                buildUpdateRef(1),
                buildUpdateRef(2),
                buildCreateRef(3),
                buildDeleteRef(4),
                buildDeleteRef(5)
            )
        );

        CombinedSelectStorage combinedSelectStorage = new CombinedSelectStorage(unSyncedStorage, syncedStorage);
        Collection<EntityRef> refs = combinedSelectStorage.select(
            conditions,
            mockEntityClass,
            SelectConfig.Builder.anSelectConfig()
                .withCommitId(minCommitId)
                .withPage(page)
                .withSort(Sort.buildAscSort(EntityField.ID_ENTITY_FIELD))
                .build());

        // 最终数量：索引100条 + 主库UPDATE 2条 + CREATE 1条 = 103条
        // (DELETE在代码中过滤，CREATE保留)
        Assertions.assertEquals(103, page.getTotalCount());
        long[] expectedIds = new long[] {
            1, 2, 3, 9, 10, 11, 12, 13, 14, 15
        };
        Assertions.assertArrayEquals(expectedIds, refs.stream().mapToLong(r -> r.getId()).toArray());
    }

    /**
     * 测试新方案：主库查询使用 updateTime 过滤.
     * 由于新方案移除了重试机制，此测试改为验证新逻辑正常工作.
     */
    @Test
    public void testCheckFailReplay() throws Exception {
        Conditions conditions = Conditions.buildEmtpyConditions();
        Page page = new Page(1, 10);
        long minCommitId = 1000L;

        // 索引存储 - 先查询
        ConditionsSelectStorage syncedStorage = mock(ConditionsSelectStorage.class);
        when(syncedStorage.select(
            conditions,
            mockEntityClass,
            SelectConfig.Builder.anSelectConfig()
                .withCommitId(minCommitId)
                .withPage(new Page(1, page.getPageSize()))
                .withSort(Sort.buildAscSort(EntityField.ID_ENTITY_FIELD))
                .build()
        )).thenAnswer(invocation -> {
            SelectConfig config = invocation.getArgument(2, SelectConfig.class);
            config.getPage().setTotalCount(100);

            return Arrays.asList(
                buildCreateRef(9),
                buildCreateRef(10),
                buildCreateRef(11),
                buildCreateRef(12),
                buildCreateRef(13),
                buildCreateRef(14),
                buildCreateRef(15),
                buildCreateRef(16),
                buildCreateRef(17),
                buildCreateRef(18));
        });

        // 主存储 - 后查询，带 queryTime
        // 保留所有操作类型（CREATE、UPDATE），只过滤DELETE
        ConditionsSelectStorage unSyncedStorage = mock(ConditionsSelectStorage.class);
        when(unSyncedStorage.select(any(), any(), any())).thenReturn(
            Arrays.asList(
                // 2个更新, 1个创建, 2个删除(代码层过滤DELETE)
                buildUpdateRef(1),
                buildUpdateRef(2),
                buildCreateRef(3),
                buildDeleteRef(4),
                buildDeleteRef(5)
            )
        );

        CombinedSelectStorage combinedSelectStorage = new CombinedSelectStorage(unSyncedStorage, syncedStorage);
        Collection<EntityRef> refs = combinedSelectStorage.select(
            conditions,
            mockEntityClass,
            SelectConfig.Builder.anSelectConfig()
                .withCommitId(minCommitId)
                .withPage(page)
                .withSort(Sort.buildAscSort(EntityField.ID_ENTITY_FIELD))
                .build());

        // 最终数量：索引100条 + 主库UPDATE 2条 + CREATE 1条 = 103条
        // (DELETE在代码中过滤，CREATE保留)
        Assertions.assertEquals(103, page.getTotalCount());
        long[] expectedIds = new long[] {
            1, 2, 3, 9, 10, 11, 12, 13, 14, 15
        };
        Assertions.assertArrayEquals(expectedIds, refs.stream().mapToLong(r -> r.getId()).toArray());
    }

    @Test
    public void testIdSort() throws Exception {
        Conditions conditions = Conditions.buildEmtpyConditions();
        Page page = new Page(1, 4);
        long minCommitId = 1000L;

        // 索引存储 - 先查询
        List<EntityRef> indexRefs = Arrays.asList(
            buildCreateRef(7),
            buildCreateRef(80),
            buildCreateRef(99)
        );
        ConditionsSelectStorage syncedStorage = mock(ConditionsSelectStorage.class);
        when(syncedStorage.select(
            conditions,
            mockEntityClass,
            SelectConfig.Builder.anSelectConfig()
                .withCommitId(minCommitId)
                .withPage(new Page(1, 4))
                .withSort(Sort.buildAscSort(EntityField.ID_ENTITY_FIELD))
                .build()
        )).thenAnswer(invocation -> {
            SelectConfig config = invocation.getArgument(2, SelectConfig.class);
            config.getPage().setTotalCount(3);
            return indexRefs;
        });

        // 主存储 - 后查询，带 queryTime
        // 保留CREATE和UPDATE，只过滤DELETE
        List<EntityRef> masterRefs = Arrays.asList(
            buildDeleteRef(3),
            buildUpdateRef(6),
            buildCreateRef(700)
        );
        ConditionsSelectStorage unSyncedStorage = mock(ConditionsSelectStorage.class);
        when(unSyncedStorage.select(any(), any(), any())).thenReturn(masterRefs);

        CombinedSelectStorage combinedSelectStorage = new CombinedSelectStorage(unSyncedStorage, syncedStorage);
        Collection<EntityRef> refs = combinedSelectStorage.select(
            conditions, mockEntityClass, SelectConfig.Builder.anSelectConfig()
                .withCommitId(minCommitId)
                .withPage(page)
                .withSort(Sort.buildAscSort(EntityField.ID_ENTITY_FIELD))
                .build()
        );

        // 索引返回3条(7,80,99)，主库返回UPDATE 1条(6) + CREATE 1条(700)
        // 排除DELETE，总数 = 3 + 2 = 5，但分页只返回前4条
        Assertions.assertEquals(4, refs.size());
        long[] expectedIds = new long[] {
            6, 7, 80, 99
        };
        Assertions.assertArrayEquals(expectedIds, refs.stream().mapToLong(r -> r.getId()).toArray());
    }

    private static EntityRef buildCreateRef(long id) {
        return buildEntityRef(id, OperationType.CREATE);
    }

    private static EntityRef buildUpdateRef(long id) {
        return buildEntityRef(id, OperationType.UPDATE);
    }

    private static EntityRef buildDeleteRef(long id) {
        return buildEntityRef(id, OperationType.DELETE);
    }

    private static EntityRef buildEntityRef(long id, OperationType type) {
        return EntityRef.Builder.anEntityRef().withId(id).withOp(type.getValue()).build();
    }
}