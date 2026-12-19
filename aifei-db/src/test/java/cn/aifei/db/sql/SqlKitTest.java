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

package cn.aifei.db.sql;

import cn.aifei.db.core.SqlPara;
import cn.aifei.db.util.Kv;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SqlKitTest {

    private final SqlKit sqlKit = new SqlKit("test");

    @Test
    public void negatedPrefixAndSuffixBindPatternsInOrder() {
        String sql = "SELECT * FROM users #WHERE(name, 'NOT STARTS WITH', prefix) "
                + "#AND(email, 'NOT ENDS WITH', suffix)";
        Kv filter = Kv.of("prefix", "test").set("suffix", "@example.org");

        SqlPara result = sqlKit.getSqlPara(sql, filter);

        assertEquals("SELECT * FROM users WHERE name NOT LIKE ? AND email NOT LIKE ?", result.getSql());
        assertEquals(Arrays.asList("test%", "%@example.org"), result.getPara());
    }

    @Test
    public void negatedMatchesSkipNullAndEmptyValues() {
        String sql = "select * from users #where(name, 'not starts with', prefix) "
                + "#and(email, 'not ends with', suffix)";
        Kv filter = Kv.of("prefix", null).set("suffix", "");

        SqlPara result = sqlKit.getSqlPara(sql, filter);

        assertEquals("select * from users", result.getSql().trim());
        assertTrue(result.getPara() == null || result.getPara().isEmpty());
    }
}
