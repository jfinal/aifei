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
import cn.aifei.enjoy.Template;
import cn.aifei.enjoy.TemplateException;
import cn.aifei.enjoy.source.StringSource;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class SqlKitTest {

    private final SqlKit sqlKit = new SqlKit("test");

    @Test
    public void nullMapIsRejectedByAllRenderPaths() {
        String sql = "UPDATE users SET enabled = 0 #where(id, '=', id)";
        Map<?, ?> data = null;
        sqlKit.addSql("disable", sql);

        NullPointerException error = assertThrows(NullPointerException.class, () -> sqlKit.getSqlPara(sql, data));
        assertEquals("SQL parameter map can not be null.", error.getMessage());
        assertThrows(NullPointerException.class, () -> sqlKit.getSqlPara("update", sql, data));
        assertThrows(NullPointerException.class, () -> sqlKit.getSqlParaById("disable", data));
    }

    @Test
    public void skippedWhereDoesNotAffectNextQueryUsingSameMap() {
        Kv filter = Kv.of("age", 18);
        sqlKit.getSqlPara("SELECT * FROM users #where(name, '=', name)", filter);

        SqlPara result = sqlKit.getSqlPara("SELECT * FROM users WHERE active = 1 #and(age, '>', age)", filter);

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

        assertThrows(TemplateException.class, () -> sqlKit.getSqlPara(sql, filter));
        assertEquals(original, filter);
    }

    @Test
    public void cachedTemplateSharesStateWithFunctionsOnlyWithinOneRender() {
        String sql = "#define byAge()#AND(age, '>', age)#end\n"
                + "SELECT * FROM users #WHERE(name, '=', name) #@byAge() #ORDERBY(age)";
        Map<?, ?> filter = Collections.unmodifiableMap(Kv.of("age", 18)
                .set("orderBy", Kv.of("field", "age").set("order", "desc")));

        SqlPara first = sqlKit.getSqlPara("users", sql, filter);
        SqlPara second = sqlKit.getSqlParaById("users", Collections.singletonMap("name", "James"));

        assertEquals("SELECT * FROM users WHERE age > ? ORDER BY age DESC", first.getSql().replaceAll("\\s+", " "));
        assertEquals(Collections.singletonList(18), first.getPara());
        assertEquals("SELECT * FROM users WHERE name = ?", second.getSql().trim());
        assertEquals(Collections.singletonList("James"), second.getPara());
        assertEquals("users", second.getId());
    }

    @Test
    public void positionalParametersRemainAvailableToDirectivesAndExpressions() {
        String sql = "SELECT * FROM users WHERE id = #P(1) AND age > #para(_PARA_ARRAY_[0])";
        SqlPara direct = sqlKit.getSqlPara(sql, 18, 1);
        SqlPara cached = sqlKit.getSqlPara("users", sql, 20, 2);
        SqlPara byId = sqlKit.getSqlParaById("users", 22, 3);

        assertEquals("SELECT * FROM users WHERE id = ? AND age > ?", direct.getSql());
        assertEquals(Arrays.asList(1, 18), direct.getPara());
        assertEquals(Arrays.asList(2, 20), cached.getPara());
        assertEquals(Arrays.asList(3, 22), byId.getPara());
        assertTrue(byId.isEnjoySql());
    }

    @Test
    public void skippedInAndBetweenLeaveWhereForFirstEffectiveCondition() {
        String sql = "SELECT * FROM users #where(id, 'in', ids) #and(age, 'between', ages) "
                + "#and(deleted, 'is null') #and(score, 'between', scores) #and(role, 'in', roles)";
        Kv filter = Kv.of("ids", Collections.emptyList()).set("ages", Arrays.asList(null, 30))
                .set("deleted", null).set("scores", new int[]{80, 90}).set("roles", Arrays.asList("a", "b"));

        SqlPara result = sqlKit.getSqlPara(sql, filter);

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

        SqlPara result = sqlKit.getSqlPara(sql, filter);

        assertEquals("SELECT * FROM users WHERE name LIKE ? AND email NOT LIKE ? "
                + "AND nickname LIKE ? AND address NOT LIKE ?", result.getSql());
        assertEquals(Arrays.asList("A_B", "test%", "%A_B%", "%test%%"), result.getPara());
    }

    @Test
    public void rawLikeOperatorsBindNumbersAsStrings() {
        String sql = "SELECT * FROM users #where(code, 'like raw', code) #and(code, 'not like raw', excluded)";
        SqlPara result = sqlKit.getSqlPara(sql, Kv.of("code", 123).set("excluded", 456L));

        assertEquals(Arrays.asList("123", "456"), result.getPara());
    }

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
    public void likeOperatorsSkipNullAndEmptyValues() {
        String sql = "select * from users #where(name, 'not starts with', prefix) #and(email, 'not ends with', suffix) "
                + "#and(name, 'like raw', prefix) #and(email, 'not like raw', suffix)";
        Kv filter = Kv.of("prefix", null).set("suffix", "");

        SqlPara result = sqlKit.getSqlPara(sql, filter);

        assertEquals("select * from users", result.getSql().trim());
        assertTrue(result.getPara() == null || result.getPara().isEmpty());
    }
}
