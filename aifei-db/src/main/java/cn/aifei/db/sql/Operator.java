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

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * #where 和 #and 指令的第二个参数支持以下操作符，大小写规则见 {@link #of(String)}。
 * <pre>{@code
 *   =
 *   !=
 *   <>
 *   >
 *   >=
 *   <
 *   <=
 *   between
 *   not between
 *   in
 *   not in
 *   is null
 *   is not null
 *   like
 *   not like
 *   like raw
 *   not like raw
 *   contains
 *   not contains
 *   starts with
 *   not starts with
 *   ends with
 *   not ends with
 * }</pre>
 *
 * 其中 is null 与 is not null 操作符没有参数，其它操作符均只有 1 个参数。
 */
public enum Operator {

    EQUAL("="),
    NOT_EQUAL("!="),

    GREATER(">"),
    GREATER_OR_EQUAL(">="),

    LESS("<"),
    LESS_OR_EQUAL("<="),

    IN("IN"),
    NOT_IN("NOT IN"),

    BETWEEN("BETWEEN"),
    NOT_BETWEEN("NOT BETWEEN"),

    IS_NULL("IS NULL"),
    IS_NOT_NULL("IS NOT NULL"),

    LIKE("LIKE", LikeMode.BOTH),
    NOT_LIKE("NOT LIKE", LikeMode.BOTH),

    // like 扩展操作符
    LIKE_RAW("LIKE RAW", "LIKE", LikeMode.NONE),
    NOT_LIKE_RAW("NOT LIKE RAW", "NOT LIKE", LikeMode.NONE),

    CONTAINS("CONTAINS", "LIKE", LikeMode.BOTH),
    NOT_CONTAINS("NOT CONTAINS", "NOT LIKE", LikeMode.BOTH),

    STARTS_WITH("STARTS WITH", "LIKE", LikeMode.RIGHT),
    NOT_STARTS_WITH("NOT STARTS WITH", "NOT LIKE", LikeMode.RIGHT),

    ENDS_WITH("ENDS WITH", "LIKE", LikeMode.LEFT),
    NOT_ENDS_WITH("NOT ENDS WITH", "NOT LIKE", LikeMode.LEFT);

    private final String key;
    private final String sql;
    private final LikeMode likeMode;

    static final Map<String, Operator> cache = createCache();

    private static Map<String, Operator> createCache() {
        Map<String, Operator> ret = new HashMap<>();
        for (Operator op : values()) {
            ret.put(op.key, op);
            ret.put(op.key.toLowerCase(Locale.ROOT), op);   // 支持小写字符
        }
        ret.put("<>", NOT_EQUAL);                           // 支持 '!=' 等价操作符
        return ret;
    }

    Operator(String sql) {
        this(sql, sql, LikeMode.NONE);
    }

    Operator(String sql, LikeMode likeMode) {
        this(sql, sql, likeMode);
    }

    Operator(String key, String sql, LikeMode likeMode) {
        this.key = key;
        this.sql = sql;
        this.likeMode = likeMode;
    }

    /**
     * 操作符支持全大写或全小写，单词之间用一个空格，首尾不能有空格。
     * 另支持 {@code <>} 作为 {@code !=} 的别名。
     */
    public static Operator of(String key) {
        return cache.get(key);
    }

    public String sql() {
        return sql;
    }

    /**
     * 统一调用 {@code value.toString()}，让 JDBC 按字符串绑定 LIKE 匹配模式，
     * 避免不同驱动和数据库对非字符串参数的隐式转换差异。
     * 例如，PostgreSQL 不会将整数参数隐式转换为文本进行 LIKE 匹配。
     * 直接绑定原对象时，H2 可能无法转换 {@code StringBuilder}，
     * SQLite JDBC 则可能将 {@code true} 绑定为 {@code 1}，改变匹配结果。
     *
     * <p>{@link LikeMode} 只决定如何添加 {@code %}，即使是 {@link LikeMode#NONE}
     * 也要先转成字符串。{@link String#toString()} 返回原对象，不会复制字符串。
     */
    public String toLikeValue(Object value) {
        return likeMode.wrap(value.toString());
    }

    @Override
    public String toString() {
        return sql;
    }

    public enum LikeMode {
        NONE {
            @Override
            public String wrap(String str) {
                return str;
            }
        },
        BOTH {
            @Override
            public String wrap(String str) {
                return "%" + str + "%";
            }
        },
        LEFT {
            @Override
            public String wrap(String str) {
                return "%" + str;
            }
        },
        RIGHT {
            @Override
            public String wrap(String str) {
                return str + "%";
            }
        };
        public abstract String wrap(String str);
    }
}


