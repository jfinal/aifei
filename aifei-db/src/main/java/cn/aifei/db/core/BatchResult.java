/*
 * Copyright 2011-2035 詹波 (aifei.cn)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package cn.aifei.db.core;

import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * BatchResult 封装批量操作结果
 */
public class BatchResult {

    private long totalUpdateCounts = 0;
    private final List<Integer> updateCounts = new ArrayList<>();
    private final List<Object> generatedKeys = new ArrayList<>();

    public void addUpdateCounts(int[] updateCounts) {
        if (updateCounts == null) {
            return;
        }

        // 先校验整批，避免失败时只写入部分计数
        long total = totalUpdateCounts;
        for (int count : updateCounts) {
            if (count == Statement.EXECUTE_FAILED) {
                throw new AifeiDbException("Batch statement execution failed.");
            } else if (count < 0) {
                total = Statement.SUCCESS_NO_INFO;
            } else if (total >= 0) {
                total += count;
            }
        }

        for (int count : updateCounts) {
            this.updateCounts.add(count);
        }
        totalUpdateCounts = total;
    }

    public void addGeneratedKey(Object generatedKey) {
        if (generatedKey != null) {
            this.generatedKeys.add(generatedKey);
        }
    }

    /**
     * 获取所有批次影响的总行数。任一语句影响的行数未知时，返回 {@link Statement#SUCCESS_NO_INFO}（-2）。
     */
    public long getTotalUpdateCounts() {
        return totalUpdateCounts;
    }

    /**
     * 是否能确定所有批次影响的总行数
     */
    public boolean isTotalUpdateCountsKnown() {
        return totalUpdateCounts >= 0;
    }

    /**
     * 获取 JDBC 返回的逐条原始计数，保留表示影响行数未知的负值。
     * 按 table 与 fields 分组后，计数次序与原数据可能不一致。
     * 可通过 Batch.putUpdateCountsToRow(true) 将计数存入对应的 Row 对象。
     */
    public List<Integer> getUpdateCounts() {
        return updateCounts;
    }

    /**
     * 获取插入操作生成的主键值
     * 注意：如果数据按 table 与 fields 被分成了多个组，返回的主键值次序与原数据可能不一致。
     *      可从 Row 对象中获取生成的主键值
     */
    public List<Object> getGeneratedKeys() {
        return generatedKeys;
    }
}
