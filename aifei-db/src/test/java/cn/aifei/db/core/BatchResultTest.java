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

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static java.sql.Statement.EXECUTE_FAILED;
import static java.sql.Statement.SUCCESS_NO_INFO;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class BatchResultTest {

    @Test
    public void emptyAndZeroCountsHaveKnownZeroTotal() {
        BatchResult result = new BatchResult();
        result.addUpdateCounts(null);
        result.addUpdateCounts(new int[0]);
        assertTrue(result.getUpdateCounts().isEmpty());
        assertTrue(result.isTotalUpdateCountsKnown());
        assertEquals(0L, result.getTotalUpdateCounts());

        result.addUpdateCounts(new int[]{0, 0});
        assertEquals(Arrays.asList(0, 0), result.getUpdateCounts());
        assertTrue(result.isTotalUpdateCountsKnown());
        assertEquals(0L, result.getTotalUpdateCounts());
    }

    @Test
    public void knownCountsAccumulateAsLongAcrossBatches() {
        BatchResult result = new BatchResult();
        result.addUpdateCounts(new int[]{2, 0, 5});
        assertEquals(7L, result.getTotalUpdateCounts());

        result.addUpdateCounts(new int[]{Integer.MAX_VALUE});
        assertTrue(result.isTotalUpdateCountsKnown());
        assertEquals(7L + Integer.MAX_VALUE, result.getTotalUpdateCounts());
    }

    @Test
    public void unknownCountsAreNotOffsetByKnownCounts() {
        BatchResult result = new BatchResult();
        result.addUpdateCounts(new int[]{SUCCESS_NO_INFO, SUCCESS_NO_INFO, 5});

        assertFalse(result.isTotalUpdateCountsKnown());
        assertEquals(SUCCESS_NO_INFO, result.getTotalUpdateCounts());
        assertEquals(Arrays.asList(SUCCESS_NO_INFO, SUCCESS_NO_INFO, 5), result.getUpdateCounts());
    }

    @Test
    public void unknownTotalPersistsAcrossSubsequentBatches() {
        BatchResult result = new BatchResult();
        result.addUpdateCounts(new int[]{3});
        result.addUpdateCounts(new int[]{SUCCESS_NO_INFO, SUCCESS_NO_INFO});
        assertFalse(result.isTotalUpdateCountsKnown());
        assertEquals(SUCCESS_NO_INFO, result.getTotalUpdateCounts());

        result.addUpdateCounts(new int[]{0, 1});
        assertFalse(result.isTotalUpdateCountsKnown());
        assertEquals(SUCCESS_NO_INFO, result.getTotalUpdateCounts());
        assertEquals(Arrays.asList(3, SUCCESS_NO_INFO, SUCCESS_NO_INFO, 0, 1), result.getUpdateCounts());
    }

    @Test
    public void nonStandardNegativeCountsMakeOnlyTheTotalUnknown() {
        for (int count : new int[]{-1, -4, Integer.MIN_VALUE}) {
            BatchResult result = new BatchResult();
            result.addUpdateCounts(new int[]{1, count, 5});

            assertFalse(result.isTotalUpdateCountsKnown());
            assertEquals(SUCCESS_NO_INFO, result.getTotalUpdateCounts());
            assertEquals(Arrays.asList(1, count, 5), result.getUpdateCounts());
        }
    }

    @Test
    public void failedCountRejectsTheEntireBatchEvenAfterUnknownCounts() {
        BatchResult result = new BatchResult();
        result.addUpdateCounts(new int[]{4});

        assertThrows(AifeiDbException.class, () ->
                result.addUpdateCounts(new int[]{1, -1, SUCCESS_NO_INFO, EXECUTE_FAILED}));

        assertTrue(result.isTotalUpdateCountsKnown());
        assertEquals(4L, result.getTotalUpdateCounts());
        assertEquals(Collections.singletonList(4), result.getUpdateCounts());
    }
}
