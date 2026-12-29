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

import cn.aifei.db.core.AifeiDbException;
import cn.aifei.log.Log;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Transaction 封装事务
 *
 * <pre>
 * 事务设计：
 * 1: aifei db 事务采用隐式提交设计：
 *      一切正常才会提交事务，否则回滚事务。
 *
 * 2: 以下任意情况发生都将回滚事务：
 *      rollback() 被调用，rollbackIf(true) 被调用，RollbackDecision.shouldRollback() 返回 true，
 *      异常被抛出，以及其它任何 "非成功" 事件。
 *
 *      所以，禁止提供任何可供用户调用的 commit、commitIf 这类事务提交方法或者其它 commit 触发机制，
 *      即用户可控的是回滚，不存在任何回滚因素才隐式提交。
 *
 * 3: Transaction 该类内部不能 try catch 异常（提交、回滚成功后的回调除外），必须将异常抛给
 *    TransactionExecutor 统一进行事务流程控制，以免扰乱事务流程
 * </pre>
 */
public class Transaction<R> {

    static final Log log = Log.get(Transaction.class);

    // 当前事务使用的连接，构造后不可变
    private final Connection connection;

    // 事务生命周期状态
    private State state = State.NEW;

    // 独立于生命周期状态的单向回滚决策标记，只允许从 false 变为 true
    private boolean rollbackOnly = false;

    // 隔离级别由最外层事务确定，整个事务期间保持不变
    private final Isolation isolation;

    // 开始事务前的连接状态，用于 end() 恢复
    private Integer originalIsolation;
    private Boolean originalAutoCommit;

    // 异常发生后的回调
    private Function<Exception, R> onException;

    // 正在执行 onException 回调，用于禁止复用当前事务
    private boolean executingOnException = false;

    // 事务提交成功后的回调。不提供 onBeforeCommit 回调，提交前的代码（包括回滚事务）可直接写在事务中，无需该回调
    private List<Runnable> onCommitSuccessList;

    // 事务回滚成功后的回调
    private List<Runnable> onRollbackSuccessList;

    public Transaction(Connection connection, Isolation isolation) {
        if (connection == null) {
            throw new IllegalArgumentException("connection can not be null.");
        }
        if (isolation == null) {
            throw new IllegalArgumentException("isolation can not be null.");
        }
        this.connection = connection;
        this.isolation = isolation;
    }

    /**
     * 获取当前事务 Connection
     *
     * <p>
     * 业务代码不得直接调用 Connection 的 commit、rollback、setAutoCommit、setTransactionIsolation 等事务控制方法，
     * 否则会绕过 Transaction 的状态管理。
     */
    public Connection getConnection() {
        checkOperationAllowed();
        return connection;
    }

    /**
     * 获取当前事务的隔离级别，嵌套事务与最外层事务的隔离级别相同
     */
    public Isolation getIsolation() {
        return isolation;
    }

    /**
     * 开始事务
     *
     * <p>
     * 注意：开始事务 setTransactionIsolation 必须在 setAutoCommit(false) 之前调用
     */
    void begin() throws SQLException {
        if (state != State.NEW) {
            return;
        }

        // 保存 originalIsolation 用于 end() 中恢复
        originalIsolation = connection.getTransactionIsolation();

        // 比较运算符使用 != 而非 < ，用于支持隔离级别降级
        if (originalIsolation != isolation.level) {
            connection.setTransactionIsolation(isolation.level);
        }

        originalAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        state = State.ACTIVE;
    }

    /**
     * 校验当前事务的隔离级别能否满足嵌套事务的最低要求。
     * <p>
     * 事务执行期间调用 setTransactionIsolation 可能导致隐式提交，因此嵌套事务只校验隔离级别。
     */
    void checkIsolationForNestedTransaction(Isolation requiredIsolation) {
        if (state != State.ACTIVE) {
            return;
        }

        if (isolation.level < requiredIsolation.level) {
            throw new AifeiDbException("Nested transaction requires isolation level " + requiredIsolation
                    + " but the outer transaction uses " + isolation + ".");
        }
    }

    /**
     * 回滚事务
     */
    public void rollback() {
        rollbackOnly = true;
    }

    /**
     * 若参数 condition 值为 true 则回滚事务
     *
     * @param condition true 值回滚事务，false 不作任何操作
     * @return 若回滚事务则返回 true，否则返回 false。（注：返回值与 condition 参数值相等）
     */
    public boolean rollbackIf(boolean condition) {
        if (condition) {
            rollback();
        }
        return condition;
    }

    /**
     * 判断事务是否可以提交，根据其返回的 boolean 值来决定事务的返回值。
     *
     * <pre>
     * 例子：
     *    rollbackIf(condition);
     *
     *    return tx.canCommit() ? Out.ok("成功") : Out.fail("失败");
     *
     * 注意：上例未使用 RollbackDecision 接口机制，回滚事务需要明确调用 rollback()
     *       或 rollbackIf(condition) 方法，或者抛出异常
     * </pre>
     */
    public boolean canCommit() {
        return state == State.ACTIVE && !rollbackOnly;
    }

    /**
     * 立即提交事务。仅供框架内部使用
     */
    void commitImmediately() throws SQLException {
        if (state != State.ACTIVE) {
            throw new IllegalStateException("Transaction is not active: " + state);
        }
        if (rollbackOnly) {
            throw new IllegalStateException("Transaction has been marked rollback-only");
        }

        state = State.COMMITTING;
        connection.commit();
        state = State.COMMITTED;
    }

    /**
     * 立即回滚事务。仅供框架内部使用
     */
    void rollbackImmediately() throws SQLException {
        // rollback() 抛出异常时，TransactionExecutor 可能再次调用本方法，因此必须保持幂等。
        // NEW 尚未确认开启，ROLLING_BACK 不得重试，均静默返回。
        // COMMITTED、ROLLED_BACK、COMMIT_UNKNOWN 均为终态，也静默返回。
        // COMMITTING 表示 commit() 未正常返回，仍需尝试回滚。
        // 此时即使 rollback() 正常返回，原提交结果仍未知（COMMIT_UNKNOWN），不能触发回滚成功回调。
        if (state == State.ACTIVE || state == State.COMMITTING) {
            boolean wasCommitting = state == State.COMMITTING;
            state = State.ROLLING_BACK;
            connection.rollback();
            state = wasCommitting ? State.COMMIT_UNKNOWN : State.ROLLED_BACK;
        }
    }

    /**
     * 结束事务。
     *
     * <p>
     * 注意：结束事务 setAutoCommit 必须在 setTransactionIsolation 之前调用
     */
    void end() throws SQLException {
        // 仅在事务尚未成功开启，或 JDBC commit()/rollback() 正常返回后恢复连接状态。
        // 未决事务中改变 autoCommit，JDBC 规定可能直接提交当前事务；
        // 未决事务中改变 transactionIsolation 的行为由驱动定义，也允许提交当前事务。
        if (state != State.NEW && state != State.COMMITTED && state != State.ROLLED_BACK && state != State.COMMIT_UNKNOWN) {
            return;
        }

        // 恢复为 originalAutoCommit
        if (originalAutoCommit != null) {
            connection.setAutoCommit(originalAutoCommit);
        }

        // 恢复为 originalIsolation
        if (originalIsolation != null && originalIsolation != isolation.level) {
            connection.setTransactionIsolation(originalIsolation);
        }
    }

    /**
     * 设置当前层级的异常回调。顶层局部回调优先于全局回调，其返回值作为 transaction(...) 的返回值；
     * 嵌套层回调的返回值被忽略，异常继续向外传播。
     * 回调期间禁止通过当前 Transaction 或同一 DbConfig 的常规入口访问数据库、开启事务；
     * 其它 DbConfig 和直接使用 DataSource 不受限制。
     */
    public void onException(Function<Exception, R> onException) {
        this.onException = onException;     // 注意：这里必须允许 null 值，框架内部复位上层函数可能为 null
    }

    Function<Exception, R> getOnException() {
        return onException;
    }

    void checkOperationAllowed() {
        if (executingOnException) {
            throw new AifeiDbException("Database operations and transactions are not allowed in an onException callback.");
        }
    }

    R executeOnException(Function<Exception, R> onException, Exception exception) {
        executingOnException = true;
        try {
            return onException.apply(exception);
        } finally {
            executingOnException = false;
        }
    }

    // 辅助 TransactionExecutor 正确调用嵌套事务各层级 onException
    Function<Exception, R> getAndRemoveOnException() {
        Function<Exception, R> ret = onException;
        onException = null;
        return ret;
    }

    /**
     * 注册事务提交成功后的回调，按注册顺序的逆序执行。
     * 同一线程、同一 DbConfig 的嵌套事务共用回调列表，仅在最外层事务成功提交后执行，回滚时跳过。
     * 回调在连接关闭和 ThreadLocal 清理后执行，其中的数据库操作不属于当前事务。
     * 回调抛出的 Exception 仅记录日志，Error 仍向外抛出。
     *
     * <p>例如，撤销一个角色的权限会影响多个账户的授权结果。读写方共用一个进程内版本号：
     * <pre>{@code
     * private static final AtomicLong authorizationVersion = new AtomicLong();
     *
     * // 查询授权时先固定缓存键，本地缓存未命中时再查库
     * boolean authorize(int accountId, String actionPath) {
     *     String key = authorizationVersion.get() + ":" + accountId + ":" + actionPath;
     *     return cache.get("authorization", key, Duration.ofMinutes(10),
     *             () -> hasActionPermission(accountId, actionPath));
     * }
     *
     * // 撤销角色的全部显式授权，提交成功后再推进缓存版本
     * int revokePermissions(int roleId) {
     *     return Db.transaction(tx -> {
     *         int count = Db.deleteBy("role_permission", "role_id", roleId);
     *         tx.onCommitSuccess(authorizationVersion::incrementAndGet);
     *         return count;
     *     });
     * }
     * }</pre>
     * 若在提交前推进版本，并发查询可能把尚未撤销的权限写入新键。提交后再推进版本，
     * 此后的请求使用新键。撤权前已查到“允许”的请求即使稍后才回填，也只写入旧键，旧条目到期后回收。
     */
    public void onCommitSuccess(Runnable onCommitSuccess) {
        if (onCommitSuccess != null) {
            if (onCommitSuccessList == null) {
                onCommitSuccessList = new ArrayList<>(3);
            }
            onCommitSuccessList.add(onCommitSuccess);
        }
    }

    /**
     * 注册事务回滚成功后的回调。仅当最外层事务未尝试提交且回滚成功时执行。
     * 若 commit() 抛出异常，即使随后 rollback() 正常返回，提交结果仍不确定，跳过回调。
     * 嵌套事务共享回调列表，在连接关闭和 ThreadLocal 清理后，按注册顺序的逆序执行。
     * 回调抛出的 Exception 仅记录日志，Error 仍向外抛出。
     *
     * <p>例如，事务回滚后删除本次上传的文件：
     * <pre>{@code
     * Db.transaction(tx -> {
     *     String key = storage.upload(file);
     *     tx.onRollbackSuccess(() -> storage.delete(key));
     *     return Db.insert(Row.of("attachment").set("file_key", key));
     * });
     * }</pre>
     */
    public void onRollbackSuccess(Runnable onRollbackSuccess) {
        if (onRollbackSuccess != null) {
            if (onRollbackSuccessList == null) {
                onRollbackSuccessList = new ArrayList<>(3);
            }
            onRollbackSuccessList.add(onRollbackSuccess);
        }
    }

    void executeCompletionCallbacks() {
        if (state == State.COMMITTED) {
            executeCallbacks(onCommitSuccessList);
        } else if (state == State.ROLLED_BACK) {
            executeCallbacks(onRollbackSuccessList);
        }
    }

    private static void executeCallbacks(List<Runnable> callbacks) {
        if (callbacks == null) {
            return;
        }

        // 回调按注册顺序的逆序执行（后注册的先执行）
        for (int i = callbacks.size() - 1; i >= 0; i--) {
            try {
                callbacks.get(i).run();
            } catch (Exception e) {
                log.error(e.getMessage(), e);   // 未抛出的异常做日志
            }
        }
    }

    /**
     * 事务控制的生命周期状态。
     *
     * <p>
     * rollbackOnly 与生命周期状态在语义上正交：state 描述 JDBC 事务所处的执行阶段；
     * rollbackOnly 是 ACTIVE 阶段上的单向回滚决策标记。将它置为 true 不会改变 state
     * 或立即执行 JDBC 回滚：事务仍保持 ACTIVE 并可继续执行数据库操作，只是永久失去
     * 提交资格，最终由 TransactionExecutor 统一回滚。
     *
     * <pre>
     * 提交：NEW -> ACTIVE -> COMMITTING -> COMMITTED
     * 回滚：NEW -> ACTIVE -> ROLLING_BACK -> ROLLED_BACK
     * 提交未正常返回后尝试回滚：COMMITTING -> ROLLING_BACK -> COMMIT_UNKNOWN
     *
     * COMMITTING 和 ROLLING_BACK 在 JDBC 调用前设置。调用未正常返回时，
     * 状态保持不变，表示操作结果尚未确认。
     * </pre>
     */
    private enum State {

        /** Transaction 已创建，begin() 尚未成功完成 */
        NEW,

        /** begin() 已成功完成，尚未进入提交或回滚流程 */
        ACTIVE,

        /** 已进入提交流程；commit() 未正常返回时表示提交结果尚未确认 */
        COMMITTING,

        /** 已确认提交成功 */
        COMMITTED,

        /** 已进入回滚流程；rollback() 未正常返回时表示回滚结果尚未确认 */
        ROLLING_BACK,

        /** 已确认回滚成功 */
        ROLLED_BACK,

        /** commit() 未正常返回，后续 rollback() 已正常返回，原提交结果仍未知 */
        COMMIT_UNKNOWN
    }
}
