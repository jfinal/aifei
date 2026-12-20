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
enum Operator {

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

    // SQL 模式匹配，保留参数中的通配符
    LIKE("LIKE", "LIKE", LikeMode.LIKE),
    NOT_LIKE("NOT LIKE", "NOT LIKE", LikeMode.LIKE),

    LIKE_RAW("LIKE RAW", "LIKE", LikeMode.RAW),
    NOT_LIKE_RAW("NOT LIKE RAW", "NOT LIKE", LikeMode.RAW),

    // 字面量匹配，自动转义参数中的通配符
    CONTAINS("CONTAINS", "LIKE", LikeMode.CONTAINS),
    NOT_CONTAINS("NOT CONTAINS", "NOT LIKE", LikeMode.CONTAINS),

    STARTS_WITH("STARTS WITH", "LIKE", LikeMode.STARTS_WITH),
    NOT_STARTS_WITH("NOT STARTS WITH", "NOT LIKE", LikeMode.STARTS_WITH),

    ENDS_WITH("ENDS WITH", "LIKE", LikeMode.ENDS_WITH),
    NOT_ENDS_WITH("NOT ENDS WITH", "NOT LIKE", LikeMode.ENDS_WITH);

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
        this(sql, sql, null);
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
    static Operator of(String key) {
        return cache.get(key);
    }

    String sql() {
        return sql;
    }

    // 非 LIKE 系列操作符返回 null
    LikeMode likeMode() {
        return likeMode;
    }

    @Override
    public String toString() {
        return sql;
    }

    /** LIKE 与 NOT LIKE 共享匹配规则，由同一模式决定 SQL 占位符和绑定值 */
    enum LikeMode {
        RAW         ("",  "",  false),
        LIKE        ("%", "%", false),
        CONTAINS    ("%", "%", true),
        STARTS_WITH ("",  "%", true),
        ENDS_WITH   ("%", "",  true);

        // 选用 '[' 作为转义符，转义自身时也消除了 SQL Server 中 [a-z] 这类字符范围的含义
        private static final char ESCAPE = '[';

        private final String prefix;
        private final String suffix;
        private final boolean literal;

        LikeMode(String prefix, String suffix, boolean literal) {
            this.prefix = prefix;
            this.suffix = suffix;
            this.literal = literal;
        }

        String placeholder() {
            return literal ? " ? ESCAPE '" + ESCAPE + "'" : " ?";
        }

        /**
         * 包括 RAW 在内，统一让 JDBC 按字符串绑定 LIKE 参数，避免驱动和数据库的隐式转换差异。
         * 例如 PostgreSQL 不会将整数参数隐式转换为文本，SQLite JDBC 可能将 true 绑定为 1。
         */
        String toLikeValue(Object value) {
            String str = value.toString();
            if (this == RAW) {
                return str;
            }
            if (!literal) {
                return prefix + str + suffix;
            }

            // 只转义输入内容，保留匹配模式添加的通配符
            StringBuilder ret = new StringBuilder(str.length() + 8);
            ret.append(prefix);
            for (int i = 0; i < str.length(); i++) {
                char c = str.charAt(i);
                if (c == ESCAPE || c == '%' || c == '_') {
                    ret.append(ESCAPE);
                }
                ret.append(c);
            }
            return ret.append(suffix).toString();
        }
    }
}


