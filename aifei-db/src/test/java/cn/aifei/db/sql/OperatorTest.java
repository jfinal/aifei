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

import cn.aifei.db.sql.Operator.LikeMode;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public class OperatorTest {

    @Test
    public void ofResolvesCanonicalAliasesWithoutTrimmingInput() {
        assertSame(Operator.EQUAL, Operator.of("="));
        assertSame(Operator.NOT_EQUAL, Operator.of("!="));
        assertSame(Operator.NOT_EQUAL, Operator.of("<>"));
        assertSame(Operator.IN, Operator.of("IN"));
        assertSame(Operator.IN, Operator.of("in"));
        assertSame(Operator.LIKE, Operator.of("LIKE"));
        assertSame(Operator.LIKE, Operator.of("like"));

        assertNull(Operator.of(" IN"));
        assertNull(Operator.of("In"));
        assertNull(Operator.of("unknown"));
        assertNull(Operator.of(null));
    }

    @Test
    public void ofAcceptsUpperAndLowerCaseLikeExtensions() {
        assertSame(Operator.LIKE_RAW, Operator.of("LIKE RAW"));
        assertSame(Operator.LIKE_RAW, Operator.of("like raw"));
        assertSame(Operator.NOT_LIKE_RAW, Operator.of("NOT LIKE RAW"));
        assertSame(Operator.NOT_LIKE_RAW, Operator.of("not like raw"));
        assertSame(Operator.CONTAINS, Operator.of("CONTAINS"));
        assertSame(Operator.CONTAINS, Operator.of("contains"));
        assertSame(Operator.NOT_CONTAINS, Operator.of("NOT CONTAINS"));
        assertSame(Operator.NOT_CONTAINS, Operator.of("not contains"));
        assertSame(Operator.STARTS_WITH, Operator.of("STARTS WITH"));
        assertSame(Operator.STARTS_WITH, Operator.of("starts with"));
        assertSame(Operator.NOT_STARTS_WITH, Operator.of("NOT STARTS WITH"));
        assertSame(Operator.NOT_STARTS_WITH, Operator.of("not starts with"));
        assertSame(Operator.ENDS_WITH, Operator.of("ENDS WITH"));
        assertSame(Operator.ENDS_WITH, Operator.of("ends with"));
        assertSame(Operator.NOT_ENDS_WITH, Operator.of("NOT ENDS WITH"));
        assertSame(Operator.NOT_ENDS_WITH, Operator.of("not ends with"));
    }

    @Test
    public void ofRequiresExactCaseAndSpacing() {
        assertNull(Operator.of("like RAW"));
        assertNull(Operator.of("not like  raw"));
        assertNull(Operator.of("notContains"));
        assertNull(Operator.of("STARTSWITH"));
        assertNull(Operator.of("endswith"));
        assertNull(Operator.of("Starts With"));
        assertNull(Operator.of("NOT  CONTAINS"));
        assertNull(Operator.of("not starts  with"));
        assertNull(Operator.of("NOT ends WITH"));
        assertNull(Operator.of("CONTAINS "));
    }

    @Test
    public void negationSharesTheSameLikeMode() {
        assertNull(Operator.EQUAL.likeMode());
        assertSame(Operator.LIKE.likeMode(), Operator.NOT_LIKE.likeMode());
        assertSame(Operator.LIKE_RAW.likeMode(), Operator.NOT_LIKE_RAW.likeMode());
        assertSame(Operator.CONTAINS.likeMode(), Operator.NOT_CONTAINS.likeMode());
        assertSame(Operator.STARTS_WITH.likeMode(), Operator.NOT_STARTS_WITH.likeMode());
        assertSame(Operator.ENDS_WITH.likeMode(), Operator.NOT_ENDS_WITH.likeMode());
    }

    @Test
    public void likeModesConvertNonStringValuesToText() {
        assertEquals("AB%", LikeMode.LIKE_RAW.toLikeValue(new StringBuilder("AB%")));
        assertEquals("true", LikeMode.LIKE_RAW.toLikeValue(true));
        assertEquals("%123%", LikeMode.LIKE.toLikeValue(123));
        assertEquals("%AB[%%", LikeMode.CONTAINS.toLikeValue(new StringBuilder("AB%")));
    }

    @Test
    public void onlyLiteralModesEscapeTheInputBeforeAddingWildcards() {
        String input = "a_b%[x]";
        assertSame(input, LikeMode.LIKE_RAW.toLikeValue(input));
        assertEquals("%a_b%[x]%", LikeMode.LIKE.toLikeValue(input));
        assertEquals("%a[_b[%[[x]%", LikeMode.CONTAINS.toLikeValue(input));
        assertEquals("a[_b[%[[x]%", LikeMode.STARTS_WITH.toLikeValue(input));
        assertEquals("%a[_b[%[[x]", LikeMode.ENDS_WITH.toLikeValue(input));
    }

    @Test
    public void literalModesEscapeRepeatedAndTrailingBrackets() {
        assertEquals("%[[a-z]%", LikeMode.CONTAINS.toLikeValue("[a-z]"));
        assertEquals("%[[[[%", LikeMode.CONTAINS.toLikeValue("[["));
        assertEquals("a[[%", LikeMode.STARTS_WITH.toLikeValue("a["));
        assertEquals("%中文\\][%[_", LikeMode.ENDS_WITH.toLikeValue("中文\\]%_"));
    }
}
