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

package cn.aifei.db.transaction;

import cn.aifei.aop.Interceptor;
import cn.aifei.aop.Invocation;
import cn.aifei.argument.Argument;
import cn.aifei.db.core.AifeiDbException;
import cn.aifei.db.core.Batch;
import cn.aifei.db.core.BatchResult;
import cn.aifei.db.core.Db;
import cn.aifei.db.core.DbConfig;
import cn.aifei.db.core.DbKit;
import cn.aifei.db.core.Row;
import cn.aifei.log.Log;
import cn.aifei.log.LogFactory;
import cn.aifei.log.LogKit;
import cn.aifei.proxy.Callback;
import cn.aifei.router.Action;
import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import javax.sql.DataSource;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntUnaryOperator;
import java.util.logging.Logger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class TransactionalTest {

    private static LogFactory originalLogFactory;
    private ConnectionRecorder connection;

    @BeforeClass
    public static void installNoOpLogFactory() {
        originalLogFactory = LogKit.get().getLogFactory();
        Log noOpLog = (Log) Proxy.newProxyInstance(
                TransactionalTest.class.getClassLoader(),
                new Class<?>[]{Log.class},
                (proxy, method, args) -> defaultValue(method.getReturnType()));
        LogFactory noOpLogFactory = (LogFactory) Proxy.newProxyInstance(
                TransactionalTest.class.getClassLoader(),
                new Class<?>[]{LogFactory.class},
                (proxy, method, args) -> noOpLog);
        LogKit.get().setLogFactory(noOpLogFactory);
    }

    @AfterClass
    public static void restoreLogFactory() {
        LogKit.get().setLogFactory(originalLogFactory);
    }

    @Before
    public void setUp() {
        connection = new ConnectionRecorder();
        Connection connectionProxy = (Connection) Proxy.newProxyInstance(
                TransactionalTest.class.getClassLoader(),
                new Class<?>[]{Connection.class}, connection);
        DataSource dataSource = (DataSource) Proxy.newProxyInstance(
                TransactionalTest.class.getClassLoader(),
                new Class<?>[]{DataSource.class}, new DataSourceHandler(connectionProxy));

        DbKit.setDbUseThreadLocalConfig(true);
        DbKit.setThreadLocalConfig(new DbConfig("transactional-test", dataSource));
        Transactional.THREAD_LOCAL.remove();
    }

    @After
    public void tearDown() {
        Transactional.THREAD_LOCAL.remove();
        DbKit.removeThreadLocalConfig();
        DbKit.setDbUseThreadLocalConfig(false);
    }

    /** 指定隔离级别只影响本次事务，提交成功后执行一次回调。 */
    @Test
    public void dbTransactionUsesExplicitIsolationAndRunsCallbackAfterCommit() {
        Isolation defaultIsolation = DbKit.getConfig().getTransactionIsolation();
        connection.isolation = Connection.TRANSACTION_SERIALIZABLE;
        AtomicInteger callbacks = new AtomicInteger();

        String result = Db.transaction(Isolation.READ_COMMITTED, tx -> {
            assertEquals(Connection.TRANSACTION_READ_COMMITTED, tx.getConnection().getTransactionIsolation());
            tx.onCommitSuccess(() -> {
                assertEquals(1, connection.commitCount);
                callbacks.incrementAndGet();
            });
            return "committed";
        });

        assertEquals("committed", result);
        assertEquals(1, callbacks.get());
        assertEquals(Connection.TRANSACTION_SERIALIZABLE, connection.isolation);
        assertSame(defaultIsolation, DbKit.getConfig().getTransactionIsolation());
    }

    @Test
    public void unspecifiedIsolationLooksUpCurrentTransactionOncePerCall() {
        AtomicInteger lookups = new AtomicInteger();
        DbKit.getConfig().setTransactionKit(new TransactionKit() {
            @Override
            public Transaction<?> getTransaction() {
                lookups.incrementAndGet();
                return super.getTransaction();
            }
        });

        Db.transaction(outer -> {
            assertEquals(1, lookups.get());
            return Db.transaction(inner -> {
                assertSame(outer, inner);
                assertEquals(2, lookups.get());
                return null;
            });
        });
        assertEquals(2, lookups.get());
    }

    @Test
    public void customExecutorReceivesOnlyExplicitIsolationRequests() {
        List<Isolation> requests = new ArrayList<>();
        DbConfig config = DbKit.getConfig().setTransactionIsolation(Isolation.SERIALIZABLE);
        config.setTransactionExecutor(new TransactionExecutor() {
            @Override
            public <R> R execute(DbConfig config, Isolation isolation, Atom<R> atom) {
                requests.add(isolation);
                return super.execute(config, isolation, atom);
            }
        });

        Db.transaction(outer -> {
            assertEquals(Connection.TRANSACTION_SERIALIZABLE, outer.getConnection().getTransactionIsolation());
            Db.transaction(inner -> null);
            return Db.transaction(Isolation.READ_COMMITTED, inner -> null);
        });

        assertEquals(Arrays.asList(null, null, Isolation.READ_COMMITTED), requests);
    }

    @Test
    public void dbTransactionRejectsExplicitNullIsolation() {
        assertThrows(IllegalArgumentException.class, () -> Db.transaction(null, tx -> null));
        assertEquals(0, connection.commitCount);
        assertEquals(0, connection.rollbackCount);
    }

    @Test
    public void unspecifiedIsolationInheritsOuterIsolationEvenWhenDefaultIsHigher() {
        DbKit.getConfig().setTransactionIsolation(Isolation.REPEATABLE_READ);

        int nestedIsolation = Db.transaction(Isolation.READ_COMMITTED, outer -> Db.transaction(inner -> {
            assertSame(outer, inner);
            return inner.getConnection().getTransactionIsolation();
        }));

        assertEquals(Connection.TRANSACTION_READ_COMMITTED, nestedIsolation);
        assertEquals(1, connection.commitCount);
        assertEquals(0, connection.rollbackCount);

        int nextIsolation = Db.transaction(tx -> tx.getConnection().getTransactionIsolation());
        assertEquals(Connection.TRANSACTION_REPEATABLE_READ, nextIsolation);
    }

    @Test
    public void explicitIsolationIsCheckedEvenWhenItMatchesTheConfiguredDefault() {
        DbKit.getConfig().setTransactionIsolation(Isolation.REPEATABLE_READ);

        String result = Db.transaction(Isolation.READ_COMMITTED, outer -> {
            outer.onException(exception -> {
                assertTrue(exception instanceof AifeiDbException);
                assertEquals(1, connection.rollbackCount);
                return "fallback";
            });
            return Db.transaction(Isolation.REPEATABLE_READ, inner -> {
                fail("Nested atom must not run");
                return "unused";
            });
        });

        assertEquals("fallback", result);
        assertEquals(0, connection.commitCount);
        assertEquals(1, connection.rollbackCount);
    }

    /** 显式回滚后可以在回调中开启新事务。 */
    @Test
    public void rollbackSuccessCallbackMayStartFreshTransaction() {
        Db.transaction(Isolation.READ_COMMITTED, tx -> {
            tx.onCommitSuccess(() -> fail("Callback must not run after rollback"));
            tx.onRollbackSuccess(() -> Db.transaction(fresh -> {
                assertEquals(1, connection.rollbackCount);
                assertTrue(fresh.canCommit());
                return null;
            }));
            tx.rollback();
            return null;
        });

        assertEquals(1, connection.commitCount);
        assertEquals(1, connection.rollbackCount);
    }

    @Test
    public void batchSizeDefaultsTo1000AndAllowsLargerBatches() {
        Batch batch = Db.batch();
        assertEquals(1000, batch.batchSize());
        assertThrows(IllegalArgumentException.class, () -> batch.batchSize(0));
        assertThrows(IllegalArgumentException.class, () -> batch.batchSize(-1));

        batch.batchSize(1500).execute(Collections.nCopies(1501, "update item set price = price + 1"));

        assertEquals(Arrays.asList(1500, 1), connection.batchSizes);
        assertEquals(1500, batch.batchSize());
        assertEquals(1000, Db.batch().batchSize());
    }

    @Test
    public void defaultBatchSizeSplitsParametersAndCommitsOnce() {
        BatchResult result = Db.batchExecute("update item set price = price + ?",
                Collections.nCopies(2001, new Object[]{1}));

        assertEquals(Arrays.asList(1000, 1000, 1), connection.batchSizes);
        assertEquals(2001, result.getTotalUpdateCounts());
        assertEquals(1, connection.commitCount);
        assertEquals(0, connection.rollbackCount);
    }

    @Test
    public void defaultBatchSizeExecutesFullSqlBatchesWithoutEmptyTail() {
        Db.batchExecute(Collections.nCopies(2000, "update item set price = price + 1"));

        assertEquals(Arrays.asList(1000, 1000), connection.batchSizes);
        assertEquals(1, connection.commitCount);
    }

    @Test
    public void defaultBatchSizeAppliesToEachInsertAndUpdateGroup() {
        List<Row> rows = new ArrayList<>();
        for (int i = 1; i <= 1002; i++) {
            rows.add(Row.of("item").id(i).set("price", i));
        }
        rows.add(Row.of("item").id(1003).set("stock", 1));

        Db.transaction(tx -> {
            Db.batchInsert(rows);
            Db.batchUpdate(rows);
            assertEquals(0, connection.commitCount);
            return null;
        });

        assertEquals(Arrays.asList(1000, 2, 1, 1000, 2, 1), connection.batchSizes);
        assertEquals(1, connection.commitCount);
    }

    @Test
    public void multipleBatchesCommitOnce() {
        BatchResult result = Db.batch().batchSize(2).execute(
                "insert into item(id) values(?)", new Object[][]{{1}, {2}, {3}, {4}, {5}});

        assertEquals(Arrays.asList(2, 2, 1), connection.batchSizes);
        assertEquals(5, result.getTotalUpdateCounts());
        assertEquals(1, connection.commitCount);
        assertEquals(0, connection.rollbackCount);
    }

    @Test
    public void unknownUpdateCountsArePreservedOnRowsAndAllowCommit() {
        connection.updateCountForBatch = batch -> Statement.SUCCESS_NO_INFO;
        List<Row> rows = Arrays.asList(Row.of("item").id(1), Row.of("item").id(2));

        BatchResult result = Db.batch().putUpdateCountsToRow(true).insert(rows);

        assertFalse(result.isTotalUpdateCountsKnown());
        assertEquals(Statement.SUCCESS_NO_INFO, result.getTotalUpdateCounts());
        for (Row row : rows) {
            assertEquals(Statement.SUCCESS_NO_INFO, row.getObject("updateCounts"));
        }
        assertEquals(1, connection.commitCount);
        assertEquals(0, connection.rollbackCount);
    }

    @Test
    public void nonStandardNegativeCountAllowsLaterBatchesAndCommit() {
        connection.updateCountForBatch = batch -> batch == 2 ? -1 : 1;
        List<Row> rows = Arrays.asList(Row.of("item").id(1), Row.of("item").id(2), Row.of("item").id(3));

        BatchResult result = Db.batch().batchSize(1).putUpdateCountsToRow(true).insert(rows);

        assertEquals(Arrays.asList(1, 1, 1), connection.batchSizes);
        assertFalse(result.isTotalUpdateCountsKnown());
        assertEquals(Statement.SUCCESS_NO_INFO, result.getTotalUpdateCounts());
        assertEquals(Arrays.asList(1, -1, 1), result.getUpdateCounts());
        assertEquals(-1, rows.get(1).getObject("updateCounts"));
        assertEquals(1, connection.commitCount);
        assertEquals(0, connection.rollbackCount);
    }

    @Test
    public void failedUpdateCountRollsBackEvenWhenDriverReturnsNormally() {
        connection.updateCountForBatch = batch -> Statement.EXECUTE_FAILED;

        assertThrows(AifeiDbException.class, () ->
                Db.batchExecute(Collections.singletonList("delete from item where id = 1")));

        assertEquals(0, connection.commitCount);
        assertEquals(1, connection.rollbackCount);
    }

    @Test
    public void beforeCommitCanRollBackAllSqlBatches() {
        DbKit.getConfig().setOnBeforeTransactionCommit((tx, result) -> tx.rollback());

        Db.batch().batchSize(1).execute(Arrays.asList(
                "delete from item where id = 1", "delete from item where id = 2"));

        assertEquals(Arrays.asList(1, 1), connection.batchSizes);
        assertEquals(0, connection.commitCount);
        assertEquals(1, connection.rollbackCount);
    }

    @Test
    public void nestedBatchesRespectOuterRollbackEvenWhenAlreadyMarked() {
        List<Row> rows = Arrays.asList(
                Row.of("item").id(1).set("price", 10),
                Row.of("item").id(2).set("price", 20));
        AtomicInteger callbacks = new AtomicInteger();

        Db.transaction(tx -> {
            tx.onCommitSuccess(() -> fail("Batch must not commit the outer transaction"));
            tx.onRollbackSuccess(callbacks::incrementAndGet);
            Db.batch().batchSize(1).insert(rows);
            tx.rollback();
            Db.batch().batchSize(1).update(rows);
            assertEquals(0, connection.rollbackCount);
            assertEquals(0, callbacks.get());
            return null;
        });

        assertEquals(Arrays.asList(1, 1, 1, 1), connection.batchSizes);
        assertEquals(0, connection.commitCount);
        assertEquals(1, connection.rollbackCount);
        assertEquals(1, callbacks.get());
    }

    @Test
    public void caughtFailureInSecondBatchStillRollsBackFirstBatch() {
        connection.failOnBatch = 2;

        Db.transaction(tx -> {
            assertThrows(AifeiDbException.class, () -> Db.batch().batchSize(2).execute(
                    "insert into item(id) values(?)", new Object[][]{{1}, {2}, {3}, {4}, {5}}));
            assertFalse(tx.canCommit());
            return null;
        });

        assertEquals(Arrays.asList(2, 2), connection.batchSizes);
        assertEquals(0, connection.commitCount);
        assertEquals(1, connection.rollbackCount);
    }

    @Test
    public void transactionArgumentInjectsCurrentTransactionAndMayRollback() throws Exception {
        TransactionArgument argument = new TransactionArgument();
        AtomicReference<Transaction<?>> injected = new AtomicReference<>();
        Invocation invocation = invocation(args -> {
            injected.set(argument.getValue(null, null));
            assertSame(Transactional.getTransaction(), injected.get());
            injected.get().rollback();
            return "rolled-back";
        });

        new Transactional().intercept(invocation);

        assertEquals("rolled-back", invocation.getReturnValue());
        assertEquals(0, connection.commitCount);
        assertEquals(1, connection.rollbackCount);
        assertNull(Transactional.getTransaction());
    }

    @Test
    public void exceptionCallbackReturnValueIsWrittenBackToInvocation() throws Exception {
        RuntimeException expected = new RuntimeException("action");
        AtomicReference<Exception> callbackArgument = new AtomicReference<>();
        Invocation invocation = invocation(args -> {
            Transaction<String> transaction = currentTransaction();
            transaction.onException(exception -> {
                callbackArgument.set(exception);
                return "fallback";
            });
            throw expected;
        });

        new Transactional().intercept(invocation);

        assertEquals("fallback", invocation.getReturnValue());
        assertSame(expected, callbackArgument.get());
        assertEquals(0, connection.commitCount);
        assertEquals(1, connection.rollbackCount);
        assertNull(Transactional.getTransaction());
    }

    @Test
    public void actionErrorRollsBackWithoutInvokingExceptionCallback() throws Exception {
        ErrorAction target = new ErrorAction();
        AtomicReference<Exception> callbackArgument = new AtomicReference<>();
        DbKit.getThreadLocalConfig().setOnTransactionException(exception -> {
            callbackArgument.set(exception);
            return "fallback";
        });
        Action action = new Action("/test/run", "/test", new Interceptor[]{new Transactional()},
                ErrorAction.class, ErrorAction.class.getMethod("run"), new Argument<?, ?, ?>[0]);
        Invocation invocation = new Invocation(action, target, null, null);

        try {
            invocation.invoke();
            fail("Expected AssertionError");
        } catch (AssertionError actual) {
            assertSame(target.failure, actual);
        }

        assertNull(callbackArgument.get());
        assertEquals(0, connection.commitCount);
        assertEquals(1, connection.rollbackCount);
        assertNull(Transactional.getTransaction());
    }

    @Test
    public void nestedTransactionalInvocationRestoresOuterTransaction() throws Exception {
        AtomicReference<Transaction<?>> outerTransaction = new AtomicReference<>();
        Invocation inner = invocation(args -> {
            assertSame(outerTransaction.get(), Transactional.getTransaction());
            return "inner";
        });
        Invocation outer = invocation(args -> {
            outerTransaction.set(Transactional.getTransaction());
            new Transactional().intercept(inner);
            assertSame(outerTransaction.get(), Transactional.getTransaction());
            return "outer";
        });

        new Transactional().intercept(outer);

        assertEquals("inner", inner.getReturnValue());
        assertEquals("outer", outer.getReturnValue());
        assertEquals(1, connection.commitCount);
        assertEquals(0, connection.rollbackCount);
        assertNull(Transactional.getTransaction());
    }

    @Test
    public void transactionArgumentFailsFastOutsideTransactionalInterceptor() {
        try {
            new TransactionArgument().getValue(null, null);
            fail("IllegalStateException expected");
        } catch (IllegalStateException actual) {
            assertEquals("TransactionArgument requires Transactional interceptor.", actual.getMessage());
        }
    }

    private static Invocation invocation(Callback callback) throws NoSuchMethodException {
        Method method = Object.class.getMethod("toString");
        return new Invocation(null, method, new Object[0], new Interceptor[0], callback);
    }

    @SuppressWarnings("unchecked")
    private static <T> Transaction<T> currentTransaction() {
        return (Transaction<T>) Transactional.getTransaction();
    }

    private static Object defaultValue(Class<?> returnType) {
        if (!returnType.isPrimitive()) {
            return null;
        }
        if (returnType == boolean.class) {
            return false;
        }
        if (returnType == byte.class) {
            return (byte) 0;
        }
        if (returnType == short.class) {
            return (short) 0;
        }
        if (returnType == int.class) {
            return 0;
        }
        if (returnType == long.class) {
            return 0L;
        }
        if (returnType == float.class) {
            return 0F;
        }
        if (returnType == double.class) {
            return 0D;
        }
        if (returnType == char.class) {
            return '\0';
        }
        return null;
    }

    public static class ErrorAction {
        final AssertionError failure = new AssertionError("action error");

        public void run() {
            throw failure;
        }
    }

    private static final class ConnectionRecorder implements InvocationHandler {

        boolean autoCommit = true;
        int isolation = Connection.TRANSACTION_READ_COMMITTED;
        int commitCount;
        int rollbackCount;
        final List<Integer> batchSizes = new ArrayList<>();
        IntUnaryOperator updateCountForBatch = batch -> 1;
        int failOnBatch;

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws SQLException {
            String methodName = method.getName();
            if ("getTransactionIsolation".equals(methodName)) {
                return isolation;
            }
            if ("setTransactionIsolation".equals(methodName)) {
                isolation = (Integer) args[0];
                return null;
            }
            if ("getAutoCommit".equals(methodName)) {
                return autoCommit;
            }
            if ("setAutoCommit".equals(methodName)) {
                autoCommit = (Boolean) args[0];
                return null;
            }
            if ("prepareStatement".equals(methodName) || "createStatement".equals(methodName)) {
                return Proxy.newProxyInstance(TransactionalTest.class.getClassLoader(),
                        new Class<?>[]{method.getReturnType()}, new BatchStatement());
            }
            if ("commit".equals(methodName)) {
                commitCount++;
                return null;
            }
            if ("rollback".equals(methodName)) {
                rollbackCount++;
                return null;
            }
            if ("unwrap".equals(methodName)) {
                throw new SQLException("not a wrapper");
            }
            if ("isWrapperFor".equals(methodName)) {
                return false;
            }
            return defaultValue(method.getReturnType());
        }

        private final class BatchStatement implements InvocationHandler {
            private int size;

            @Override
            public Object invoke(Object proxy, Method method, Object[] args) throws SQLException {
                if ("addBatch".equals(method.getName())) {
                    size++;
                } else if ("executeBatch".equals(method.getName())) {
                    assertFalse(autoCommit);
                    batchSizes.add(size);
                    if (batchSizes.size() == failOnBatch) {
                        throw new SQLException("Batch failed");
                    }
                    int[] counts = new int[size];
                    Arrays.fill(counts, updateCountForBatch.applyAsInt(batchSizes.size()));
                    size = 0;
                    return counts;
                }
                return defaultValue(method.getReturnType());
            }
        }
    }

    private static final class DataSourceHandler implements InvocationHandler {

        private final Connection connection;

        DataSourceHandler(Connection connection) {
            this.connection = connection;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws SQLException {
            String methodName = method.getName();
            if ("getConnection".equals(methodName)) {
                return connection;
            }
            if ("getParentLogger".equals(methodName)) {
                return Logger.getGlobal();
            }
            if ("unwrap".equals(methodName)) {
                throw new SQLException("not a wrapper");
            }
            if ("isWrapperFor".equals(methodName)) {
                return false;
            }
            return defaultValue(method.getReturnType());
        }
    }
}
