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

    LIKE_RAW("LIKE RAW", "LIKE", LikeMode.LIKE_RAW),
    NOT_LIKE_RAW("NOT LIKE RAW", "NOT LIKE", LikeMode.LIKE_RAW),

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
        LIKE        ("%", "%", false),
        LIKE_RAW    ("",  "",  false),
        CONTAINS    ("%", "%", true),
        STARTS_WITH ("",  "%", true),
        ENDS_WITH   ("%", "",  true);

        // SQL Server 需转义 '['，而 Oracle 仅允许转义 '%'、'_' 和转义符自身，用 '[' 可同时满足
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
         * 统一调用 {@code value.toString()}，让 JDBC 按字符串绑定 LIKE 匹配模式，
         * 避免不同驱动和数据库对非字符串参数的隐式转换差异。
         * 例如，PostgreSQL 不会将整数参数隐式转换为文本进行 LIKE 匹配。
         * 直接绑定原对象时，H2 可能无法将 {@code StringBuilder} 转为文本，
         * SQLite JDBC 则可能将 {@code true} 绑定为 {@code 1}，改变匹配结果。
         *
         * <p>{@link #LIKE_RAW} 只跳过通配符转义和 {@code %} 拼接，仍需先转成字符串。
         * 若参数已是字符串，{@link String#toString()} 直接返回原对象，不会复制字符串。
         *
         * @param value 条件值，调用方已跳过 {@code null} 和空字符串
         * @return 用于 JDBC 参数绑定的 LIKE 匹配模式
         */
        String toLikeValue(Object value) {
            String str = value.toString();
            if (this == LIKE_RAW) {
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
                if (c == '%' || c == '_' || c == ESCAPE) {
                    ret.append(ESCAPE);
                }
                ret.append(c);
            }
            return ret.append(suffix).toString();
        }
    }
}


