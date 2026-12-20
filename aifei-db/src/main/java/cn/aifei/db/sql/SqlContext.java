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
import cn.aifei.enjoy.TemplateException;
import cn.aifei.enjoy.stat.Location;
import cn.aifei.enjoy.stat.Scope;

/**
 * 一次 SQL 渲染中的所有指令通过 Ctrl 共享此上下文。
 */
final class SqlContext {

    final SqlPara sqlPara;
    final Object[] paras;    // #para(n) 按下标读取的原始参数，独立于模板变量
    boolean firstCondition;  // #where 置为 true，首个生效的条件生成 WHERE 后置为 false

    SqlContext(SqlPara sqlPara, Object[] paras) {
        this.sqlPara = sqlPara;
        this.paras = paras;
    }

    static SqlContext require(Scope scope, String directive, Location location) {
        Object ctx = scope.getCtrl().getAttachment();
        if (!(ctx instanceof SqlContext)) {
            throw new TemplateException(directive +
                    " requires a valid SQL context. Use sql(...) or sqlById(...) and do not overwrite Ctrl.attachment.",
                    location
            );
        }
        return (SqlContext) ctx;
    }
}

