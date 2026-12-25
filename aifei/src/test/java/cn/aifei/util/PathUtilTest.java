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

package cn.aifei.util;

import cn.aifei.config.Settings;
import cn.aifei.core.Aifei;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class PathUtilTest {

    private final Path home = Paths.get("app").toAbsolutePath().normalize();
    private final Settings<?, ?> settings = new Settings<>();
    private final Settings<?, ?> previousSettings = Aifei.getSettings();
    private final Path previousHome = PathUtil.appHome;
    private final Path previousWebRoot = PathUtil.webRootPath;
    private final Path previousUpload = PathUtil.uploadPath;
    private final Path previousDownload = PathUtil.downloadPath;
    private Field settingsField;

    @Before
    public void setUp() throws Exception {
        settingsField = Aifei.class.getDeclaredField("settings");
        settingsField.setAccessible(true);
        settingsField.set(null, settings);
        PathUtil.setAppHome(home);
        PathUtil.setWebRootPath(home.resolve("src/main/webapp"));
        PathUtil.uploadPath = null;
        PathUtil.downloadPath = null;
    }

    @After
    public void tearDown() throws Exception {
        settingsField.set(null, previousSettings);
        PathUtil.appHome = previousHome;
        PathUtil.webRootPath = previousWebRoot;
        PathUtil.uploadPath = previousUpload;
        PathUtil.downloadPath = previousDownload;
    }

    @Test
    public void defaultPathsUseAppHome() {
        assertEquals(home.resolve("upload"), PathUtil.getUploadPath());
        assertEquals(home.resolve("download"), PathUtil.getDownloadPath());
    }

    @Test
    public void relativePathsUseAppHomeAndAreNormalized() {
        settings.setUploadPath("images");
        settings.setDownloadPath("../reports");

        assertEquals(home.resolve("images"), PathUtil.getUploadPath());
        assertEquals(home.getParent().resolve("reports"), PathUtil.getDownloadPath());
    }

    @Test
    public void absolutePathsAreUsedDirectly() {
        Path storage = home.resolveSibling("storage");
        settings.setUploadPath(storage.resolve("in").toString());
        settings.setDownloadPath(storage.resolve("out").toString());

        assertEquals(storage.resolve("in"), PathUtil.getUploadPath());
        assertEquals(storage.resolve("out"), PathUtil.getDownloadPath());
    }
}
