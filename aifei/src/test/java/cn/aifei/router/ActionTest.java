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

package cn.aifei.router;

import cn.aifei.aop.Clear;
import cn.aifei.aop.Interceptor;
import cn.aifei.aop.InterceptorKit;
import cn.aifei.aop.Invocation;
import cn.aifei.argument.Argument;
import java.lang.reflect.Method;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ActionTest {

    @Test
    public void hasInterceptorMatchesOnlyExactClass() throws Exception {
        Action profile = action("profile");
        assertTrue(profile.hasInterceptor(LoginInterceptor.class));
        assertFalse(profile.hasInterceptor(Interceptor.class));
    }

    @Test
    public void hasInterceptorExcludesClearedInterceptors() throws Exception {
        assertFalse(action("login").hasInterceptor(LoginInterceptor.class));
    }

    private static Action action(String name) throws Exception {
        Method method = Target.class.getMethod(name);
        Interceptor[] interceptors = InterceptorKit.get().buildAifeiInterceptor(
                new Interceptor[]{Invocation::invoke, new LoginInterceptor()}, new Interceptor[0], Target.class, method);
        return new Action("/test/" + name, "/test", interceptors, Target.class, method, new Argument<?, ?, ?>[0]);
    }

    public static class Target {
        public void profile() {}

        @Clear
        public void login() {}
    }

    public static class LoginInterceptor implements Interceptor {
        public void intercept(Invocation inv) throws Exception {
            inv.invoke();
        }
    }
}
