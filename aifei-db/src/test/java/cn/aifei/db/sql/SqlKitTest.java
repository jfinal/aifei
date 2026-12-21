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

import cn.aifei.db.core.Dao;
import cn.aifei.db.core.DbConfig;
import cn.aifei.db.core.SqlPara;
import cn.aifei.db.ext.NullDataSource;
import cn.aifei.db.util.Kv;
import cn.aifei.enjoy.Template;
import cn.aifei.enjoy.TemplateException;
import cn.aifei.enjoy.source.StringSource;
import cn.aifei.log.Log;
import cn.aifei.log.LogFactory;
import cn.aifei.log.LogKit;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class SqlKitTest {

    private static LogFactory originalLogFactory;

    @BeforeClass
    public static void installNoOpLogFactory() {
        originalLogFactory = LogKit.get().getLogFactory();
        ClassLoader loader = SqlKitTest.class.getClassLoader();
        Log log = (Log) Proxy.newProxyInstance(loader, new Class<?>[]{Log.class},
                (proxy, method, args) -> method.getReturnType() == boolean.class ? false : null);
        LogKit.get().setLogFactory((LogFactory) Proxy.newProxyInstance(loader, new Class<?>[]{LogFactory.class},
                (proxy, method, args) -> log));
    }

    @AfterClass
    public static void restoreLogFactory() {
        LogKit.get().setLogFactory(originalLogFactory);
    }

    private final Dao dao = new Dao(new DbConfig("test", NullDataSource.instance));
    private final SqlKit sqlKit = dao.config().getSqlKit();

    @Test
    public void nullMapIsRejectedBeforeTemplateLookupOrParsing() {
        String sql = "UPDATE users SET enabled = 0 #where(id, '=', id)";
        Map<?, ?> data = null;
        sqlKit.addSql("disable", sql);

        NullPointerException error = assertThrows(NullPointerException.class, () -> sqlKit.render(sql, data));
        assertEquals("SQL parameter map can not be null.", error.getMessage());
        assertThrows(NullPointerException.class, () -> sqlKit.render("#if(", data));
        assertThrows(NullPointerException.class, () -> sqlKit.renderWithId("update", sql, data));
        assertNull(sqlKit.renderById("update"));
        assertThrows(NullPointerException.class, () -> sqlKit.renderById("disable", data));
    }

    @Test
    public void daoRejectsUnknownSqlIdOnEveryOverload() {
        String sqlId = "user.missing";
        String message = "sqlId not found: " + sqlId;

        assertEquals(message, assertThrows(IllegalArgumentException.class, () -> dao.sqlById(sqlId)).getMessage());
        assertEquals(message, assertThrows(IllegalArgumentException.class, () -> dao.sqlById(sqlId, 123)).getMessage());
        assertEquals(message, assertThrows(IllegalArgumentException.class,
                () -> dao.sqlById(sqlId, Kv.of("id", 123))).getMessage());
    }

    @Test
    public void sqlKitStillReturnsNullForUnknownSqlId() {
        assertNull(sqlKit.renderById("user.missing", 123));
        assertNull(sqlKit.renderById("user.missing", Kv.of("id", 123)));
    }

    @Test
    public void jdbcKitRendersInlineAndRegisteredSqlWithBothParameterTypes() {
        DbConfig config = new DbConfig("jdbc", new NullDataSource() {
            @Override
            public Connection getConnection() {
                return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class<?>[]{Connection.class}, (proxy, method, args) -> null);
            }
        });
        String positional = "SELECT #para(0)";
        String named = "SELECT #para(id)";
        config.getSqlKit().addSql("positional", positional);
        config.getSqlKit().addSql("named", named);

        new Dao(config).call((conn, kit) -> {
            assertEquals(Collections.singletonList("Alice"), kit.render(positional, "Alice").getPara());
            assertEquals(Collections.singletonList(1), kit.render(named, Kv.of("id", 1)).getPara());
            assertEquals(Collections.singletonList("Bob"), kit.renderById("positional", "Bob").getPara());
            assertEquals(Collections.singletonList(2), kit.renderById("named", Kv.of("id", 2)).getPara());
            return null;
        });
    }

    @Test
    public void skippedWhereDoesNotAffectNextQueryUsingSameMap() {
        Kv filter = Kv.of("age", 18);
        sqlKit.render("SELECT * FROM users #where(name, '=', name)", filter);

        SqlPara result = sqlKit.render("SELECT * FROM users WHERE active = 1 #and(age, '>', age)", filter);

        assertEquals("SELECT * FROM users WHERE active = 1 AND age > ?", result.getSql());
        assertEquals(Collections.singletonList(18), result.getPara());
        assertEquals(Kv.of("age", 18), filter);
    }

    @Test
    public void failedRenderLeavesUserEntriesUntouched() {
        Kv filter = Kv.of("_SQL_PARA_", "a").set("_FIRST_CONDITION_", "b")
                .set("range", Collections.singletonList(1));
        Kv original = Kv.of().set(filter);
        String sql = "SELECT * FROM users #where(id, 'between', range)";

        assertThrows(TemplateException.class, () -> sqlKit.render(sql, filter));
        assertEquals(original, filter);
    }

    @Test
    public void cachedTemplateSharesStateWithFunctionsOnlyWithinOneRender() {
        String sql = "#define byAge()#AND(age, '>', age)#end\n"
                + "SELECT * FROM users #WHERE(name, '=', name) #@byAge() #ORDERBY(age)";
        Map<?, ?> filter = Collections.unmodifiableMap(Kv.of("age", 18)
                .set("orderBy", Kv.of("field", "age").set("order", "desc")));

        SqlPara first = sqlKit.renderWithId("users", sql, filter);
        SqlPara second = sqlKit.renderById("users", Collections.singletonMap("name", "James"));

        assertEquals("SELECT * FROM users WHERE age > ? ORDER BY age DESC", first.getSql().replaceAll("\\s+", " "));
        assertEquals(Collections.singletonList(18), first.getPara());
        assertEquals("SELECT * FROM users WHERE name = ?", second.getSql().trim());
        assertEquals(Collections.singletonList("James"), second.getPara());
        assertEquals("users", second.getId());
    }

    @Test
    public void plainSqlBindsOriginalArgumentsOnEveryRenderPath() {
        String sql = "SELECT * FROM users WHERE id = ? AND name = ? /* ? */";
        SqlPara direct = sqlKit.render(sql, 1, "Alice");
        SqlPara cached = sqlKit.renderWithId("plain", sql, 2, "Bob");
        SqlPara byId = sqlKit.renderById("plain", 3, null);

        assertEquals(sql, direct.getSql());
        assertEquals(Arrays.asList(1, "Alice"), direct.getPara());
        assertEquals(Arrays.asList(2, "Bob"), cached.getPara());
        assertEquals(Arrays.asList(3, null), byId.getPara());
        assertEquals("plain", byId.getId());
    }

    @Test
    public void stringArgumentsBindAsValuesInPlainSqlAndTemplates() {
        String sql = "SELECT * FROM users WHERE name = ?";
        SqlPara plain = dao.sql(sql, "Alice").sqlPara();
        SqlPara direct = sqlKit.render(sql, "Alice");
        SqlPara template = dao.sql("SELECT * FROM users WHERE name = #para(0)", "Alice").sqlPara();

        assertEquals(sql, direct.getSql());
        assertEquals(sql, template.getSql());
        assertEquals(Collections.singletonList("Alice"), plain.getPara());
        assertEquals(plain.getPara(), direct.getPara());
        assertEquals(plain.getPara(), template.getPara());
    }

    @Test
    public void directTemplateBindsLeadingStringWithAdditionalArguments() {
        String sql = "SELECT * FROM users WHERE name = #para(0) AND age > #para(1)";
        SqlPara result = sqlKit.render(sql, "Alice", 18);

        assertEquals("SELECT * FROM users WHERE name = ? AND age > ?", result.getSql());
        assertEquals(Arrays.asList("Alice", 18), result.getPara());
        assertNull(sqlKit.renderById(sql));
    }

    @Test
    public void renderWithIdReusesTemplateAndBindsEachCallsArguments() {
        String sql = "SELECT * FROM users WHERE name = ?";
        SqlPara first = sqlKit.renderWithId("byName", sql, "Alice");
        SqlPara second = sqlKit.renderWithId("byName", "SELECT 1", "Bob");
        SqlPara byId = sqlKit.renderById("byName", "Carol");

        assertEquals(sql, second.getSql());
        assertEquals(sql, byId.getSql());
        assertEquals(Collections.singletonList("Alice"), first.getPara());
        assertEquals(Collections.singletonList("Bob"), second.getPara());
        assertEquals(Collections.singletonList("Carol"), byId.getPara());
    }

    @Test
    public void positionalParametersFollowDirectiveOrderAndMayBeRepeated() {
        String sql = "SELECT * FROM users WHERE id = #P(1) AND age > #para(0) AND owner = #p(1)";
        SqlPara direct = sqlKit.render(sql, 18, 1);
        SqlPara cached = sqlKit.renderWithId("users", sql, 20, 2);
        SqlPara byId = sqlKit.renderById("users", 22, 3);

        assertEquals("SELECT * FROM users WHERE id = ? AND age > ? AND owner = ?", direct.getSql());
        assertEquals(Arrays.asList(1, 18, 1), direct.getPara());
        assertEquals(Arrays.asList(2, 20, 2), cached.getPara());
        assertEquals(Arrays.asList(3, 22, 3), byId.getPara());
    }

    @Test
    public void registeringSqlDefersBindingUntilExecution() {
        sqlKit.addSql("users", "SELECT * FROM users WHERE id IN #para(0, 'in') AND name LIKE #para(1, 'like')");
        SqlPara result = sqlKit.renderById("users", Arrays.asList(1, 2), "abc");

        assertEquals("SELECT * FROM users WHERE id IN (?, ?) AND name LIKE ?", result.getSql());
        assertEquals(Arrays.asList(1, 2, "%abc%"), result.getPara());
    }

    @Test(timeout = 5000)
    public void includeCanCacheAnotherSqlWithTheSameHashCode() {
        // "Aa" 和 "BB" 的 hashCode 相同，加载 #include 时会写入同一个缓存桶
        sqlKit.getEngine().setSourceFactory((path, file, encoding) -> {
            String sql = sqlKit.renderWithId("BB", "SELECT * FROM users").getSql();
            return new StringSource(sql, file);
        });
        sqlKit.addSql("Aa", "#include('base.sql') WHERE id = #para(0)");

        assertEquals("SELECT * FROM users WHERE id = ?", sqlKit.renderById("Aa", 1).getSql());
        assertEquals("SELECT * FROM users", sqlKit.renderById("BB").getSql());
    }

    @Test
    public void namedBindingsUseOnlyTheMapForTheCurrentCall() {
        sqlKit.addSql("byName", "SELECT * FROM users #if(name)WHERE name = #para(name)#end");
        SqlPara filtered = dao.sqlById("byName", Collections.singletonMap("name", "Alice")).sqlPara();
        SqlPara all = dao.sqlById("byName", Collections.emptyMap()).sqlPara();

        assertEquals("SELECT * FROM users WHERE name = ?", filtered.getSql());
        assertEquals(Collections.singletonList("Alice"), filtered.getPara());
        assertEquals("SELECT * FROM users", all.getSql().trim());
        assertEquals(0, all.getParaArray().length);
    }

    @Test
    public void positionalParametersAreIndependentOfTemplateVariables() {
        String sql = "#set(_PARA_ARRAY_ = [99]) SELECT #para(0)";
        assertEquals(Collections.singletonList(7), sqlKit.render(sql, 7).getPara());

        Map<String, Object[]> data = Collections.singletonMap("_PARA_ARRAY_", new Object[]{99});
        assertThrows(TemplateException.class, () -> sqlKit.render("SELECT #para(0)", data));
        assertThrows(TemplateException.class, () -> sqlKit.render("SELECT #para(1)", 7));
    }

    @Test
    public void functionsAndLoopsShareOnlyTheCurrentCallsArguments() {
        String sql = "#define byId()#para(1)#end\n"
                + "SELECT #@byId() #for(i : [1, 2]), #p(0)#end";
        SqlPara first = sqlKit.renderWithId("repeat", sql, 7, 8);
        SqlPara second = sqlKit.renderById("repeat", 9, 10);

        assertEquals(Arrays.asList(8, 7, 7), first.getPara());
        assertEquals(Arrays.asList(10, 9, 9), second.getPara());
    }

    @Test
    public void skippedPositionalBranchPreservesConditionBindingsAcrossDaoCalls() {
        String sql = "SELECT * FROM users #where(state, '=', 1) #if(filter.byId)AND id = #para(0)#end";
        Kv filter = Kv.of("byId", false);
        sqlKit.getEngine().addSharedObject("filter", filter);

        SqlPara direct = dao.sql(sql, 0).sqlPara();
        SqlPara cached = dao.sql("|users| " + sql, 0).sqlPara();
        SqlPara byId = dao.sqlById("users", 0).sqlPara();
        filter.set("byId", true);
        SqlPara enabled = dao.sql("|users|", 3).sqlPara();

        assertEquals("SELECT * FROM users WHERE state = ?", direct.getSql().trim());
        assertEquals(Collections.singletonList(1), direct.getPara());
        assertEquals(direct.getPara(), cached.getPara());
        assertEquals(direct.getPara(), byId.getPara());
        assertEquals("SELECT * FROM users WHERE state = ? AND id = ?", enabled.getSql().trim());
        assertEquals(Arrays.asList(1, 3), enabled.getPara());
    }

    @Test
    public void externalSqlUsesTheStructureOfEachSqlBody() {
        String fileSql = "#sql('plain')SELECT * FROM users WHERE name = ?#end\n"
                + "#sql('literal')SELECT * FROM users #where(name, 'contains', 'a_b')"
                + "#if(false) AND name = #para(0)#end#end\n"
                + "#sql('skipped')SELECT '?' #if(false)WHERE id = #para(0)#end#end";
        sqlKit.getEngine().setSourceFactory((path, file, encoding) -> new StringSource(fileSql, file));
        sqlKit.addSqlFile("users.sql");
        sqlKit.parseSqlFile();

        SqlPara plain = dao.sqlById("plain", "Alice").sqlPara();
        SqlPara literal = dao.sqlById("literal", "a_b").sqlPara();
        SqlPara skipped = dao.sqlById("skipped", 3).sqlPara();

        assertEquals(Collections.singletonList("Alice"), plain.getPara());
        assertEquals("SELECT * FROM users WHERE name LIKE ? ESCAPE '['", literal.getSql());
        assertEquals(Collections.singletonList("%a[_b%"), literal.getPara());
        assertEquals("SELECT '?'", skipped.getSql().trim());
        assertEquals(0, skipped.getParaArray().length);
    }

    @Test
    public void templatesNeverFillHandwrittenPlaceholdersFromPositionalArguments() {
        SqlPara result = dao.sql("SELECT * FROM users WHERE id = ? #orderBy(id)", 3).sqlPara();
        assertEquals(0, result.getParaArray().length);
    }

    @Test
    public void skippedInAndBetweenLeaveWhereForFirstEffectiveCondition() {
        String sql = "SELECT * FROM users #where(id, 'in', ids) #and(age, 'between', ages) "
                + "#and(deleted, 'is null') #and(score, 'between', scores) #and(role, 'in', roles)";
        Kv filter = Kv.of("ids", Collections.emptyList()).set("ages", Arrays.asList(null, 30))
                .set("deleted", null).set("scores", new int[]{80, 90}).set("roles", Arrays.asList("a", "b"));

        SqlPara result = sqlKit.render(sql, filter);

        assertEquals("SELECT * FROM users WHERE deleted IS NULL AND score BETWEEN ? AND ? AND role IN(?, ?)",
                result.getSql().replaceAll("\\s+", " "));
        assertEquals(Arrays.asList(80, 90, "a", "b"), result.getPara());
    }

    @Test
    public void missingSqlContextReportsDirectiveAndFileLocation() {
        String sql = "SELECT * FROM users\n#where(id, '=', id)";
        sqlKit.getEngine().setSourceFactory((path, file, encoding) -> new StringSource(sql, file));
        sqlKit.addSqlFile("users.sql");

        TemplateException error = assertThrows(TemplateException.class, sqlKit::parseSqlFile);

        assertTrue(error.getMessage().contains("#where requires a valid SQL context"));
        assertTrue(error.getMessage().contains("Template: \"users.sql\". Line: 2"));
    }

    @Test
    public void invalidAttachmentReportsDirectiveAndTemplateLine() {
        Template template = sqlKit.getEngine().getTemplateByString("SELECT * FROM users\nWHERE id = #para(id)");
        TemplateException error = assertThrows(TemplateException.class, () ->
                template.renderToString(Kv.of("id", 1), (ast, env, scope, writer) -> {
                    scope.getCtrl().setAttachment(new Object());
                    ast.exec(env, scope, writer);
                }));

        assertTrue(error.getMessage().contains("#para requires a valid SQL context"));
        assertTrue(error.getMessage().contains("Ctrl.attachment"));
        assertTrue(error.getMessage().contains("String template line: 2"));
    }

    @Test
    public void rawLikeOperatorsBindPatternsWithoutAddingWildcards() {
        String sql = "SELECT * FROM users #where(name, 'like raw', pattern) #and(email, 'NOT LIKE RAW', excluded) "
                + "#and(nickname, 'like', pattern) #and(address, 'not like', excluded)";
        Kv filter = Kv.of("pattern", "A_B").set("excluded", "test%");

        SqlPara result = sqlKit.render(sql, filter);

        assertEquals("SELECT * FROM users WHERE name LIKE ? AND email NOT LIKE ? "
                + "AND nickname LIKE ? AND address NOT LIKE ?", result.getSql());
        assertEquals(Arrays.asList("A_B", "test%", "%A_B%", "%test%%"), result.getPara());
    }

    @Test
    public void rawLikeOperatorsBindNumbersAsStrings() {
        String sql = "SELECT * FROM users #where(code, 'like raw', code) #and(code, 'not like raw', excluded)";
        SqlPara result = sqlKit.render(sql, Kv.of("code", 123).set("excluded", 456L));

        assertEquals(Arrays.asList("123", "456"), result.getPara());
    }

    @Test
    public void literalOperatorsEscapeOnlyTheirOwnBoundValues() {
        String sql = "SELECT * FROM users #where(name, 'contains', q) #and(code, 'starts with', q) "
                + "#and(email, 'ends with', q) #and(nickname, 'like', q) #and(address, 'like raw', q)";
        Map<String, String> filter = Collections.singletonMap("q", "a_b%[x]");

        SqlPara result = sqlKit.render(sql, filter);

        assertEquals("SELECT * FROM users WHERE name LIKE ? ESCAPE '[' AND code LIKE ? ESCAPE '[' "
                + "AND email LIKE ? ESCAPE '[' AND nickname LIKE ? AND address LIKE ?", result.getSql());
        assertEquals(Arrays.asList("%a[_b[%[[x]%", "a[_b[%[[x]%", "%a[_b[%[[x]", "%a_b%[x]%", "a_b%[x]"),
                result.getPara());
    }

    @Test
    public void cachedLiteralConditionsKeepTheSameSqlForPlainAndSpecialText() {
        String sql = "SELECT * FROM users #where(name, 'not contains', q)";
        SqlPara plain = sqlKit.renderWithId("exclude", sql, Kv.of("q", "abc"));
        SqlPara special = sqlKit.renderById("exclude", Kv.of("q", "[a-z]"));

        assertEquals("SELECT * FROM users WHERE name NOT LIKE ? ESCAPE '['", plain.getSql());
        assertEquals(plain.getSql(), special.getSql());
        assertEquals(Collections.singletonList("%abc%"), plain.getPara());
        assertEquals(Collections.singletonList("%[[a-z]%"), special.getPara());
    }

    @Test
    public void negatedPrefixAndSuffixBindPatternsInOrder() {
        String sql = "SELECT * FROM users #WHERE(name, 'NOT STARTS WITH', prefix) "
                + "#AND(email, 'NOT ENDS WITH', suffix)";
        Kv filter = Kv.of("prefix", "test_").set("suffix", "100%");

        SqlPara result = sqlKit.render(sql, filter);

        assertEquals("SELECT * FROM users WHERE name NOT LIKE ? ESCAPE '[' AND email NOT LIKE ? ESCAPE '['",
                result.getSql());
        assertEquals(Arrays.asList("test[_%", "%100[%"), result.getPara());
    }

    @Test
    public void skippedLiteralConditionsLeaveNoEscapeClauseBeforeWhere() {
        String sql = "SELECT * FROM users #where(name, 'contains', q) #and(code, 'not contains', excluded) "
                + "#and(state, '=', state) #and(email, 'ends with', suffix)";
        Kv filter = Kv.of("q", null).set("excluded", "").set("state", 1).set("suffix", "@example.org");

        SqlPara result = sqlKit.render(sql, filter);

        assertEquals("SELECT * FROM users WHERE state = ? AND email LIKE ? ESCAPE '['",
                result.getSql().replaceAll("\\s+", " "));
        assertEquals(Arrays.asList(1, "%@example.org"), result.getPara());
    }

    @Test
    public void likeOperatorsSkipNullAndEmptyValues() {
        String sql = "select * from users #where(name, 'not starts with', prefix) #and(email, 'not ends with', suffix) "
                + "#and(name, 'like raw', prefix) #and(email, 'not like raw', suffix)";
        Kv filter = Kv.of("prefix", null).set("suffix", "");

        SqlPara result = sqlKit.render(sql, filter);

        assertEquals("select * from users", result.getSql().trim());
        assertTrue(result.getPara() == null || result.getPara().isEmpty());
    }
}
