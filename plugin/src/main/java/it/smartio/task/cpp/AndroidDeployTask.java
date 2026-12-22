/**
 *
 */

package it.smartio.task.cpp;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import javax.json.Json;
import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;
import javax.json.JsonReader;
import javax.json.JsonValue;
import javax.json.JsonWriter;

import it.smartio.build.Build;
import it.smartio.common.env.Environment;
import it.smartio.common.task.Task;
import it.smartio.common.task.TaskContext;
import it.smartio.common.task.TaskList;
import it.smartio.common.task.process.ProcessTask;
import it.smartio.task.file.CopyTask;
import it.smartio.task.property.PropertyTask;
import it.smartio.task.property.Replacer;
import it.smartio.util.version.Version;

/**
 * Defines a QMake task.
 */
public class AndroidDeployTask extends TaskList {

  private static final String SOURCE_APK =
      "$" + Build.BUILD_DIR + "/%s/android-%s/%s/build/outputs/apk/release/%s-release-signed.apk";
  private static final String TARGET_APK = "$" + Build.BUILD_DIR + "/%s-$" + Build.REVISION + "-%s.apk";

  private static final String SOURCE_AAB =
      "$" + Build.BUILD_DIR + "/%s/android/%s/build/outputs/bundle/release/%s-release.aab";
  private static final String TARGET_AAB = "$" + Build.BUILD_DIR + "/%s-$" + Build.REVISION + ".aab";

  private static final String DEPLOYMENT_SETTINGS = "android-smartIO-deployment-settings.json";

  /**
   * Deployment settings written by Qt as a map with one record per ABI: the multi-ABI settings
   * need the records of all ABIs.
   */
  private static final Set<String> ABI_MAPS = new HashSet<>(Arrays.asList("qt", "architectures",
      "qtDataDirectory", "qtLibExecsDirectory", "qtLibsDirectory", "qtPluginsDirectory", "qtQmlDirectory"));

  /**
   * Deployment settings written by Qt as a list of files of one ABI, with their separator: the
   * multi-ABI settings need the files of all ABIs.
   */
  private static final Map<String, String> ABI_LISTS = new LinkedHashMap<>();
  static {
    AndroidDeployTask.ABI_LISTS.put("android-deploy-plugins", ";");
    AndroidDeployTask.ABI_LISTS.put("android-extra-libs", ",");
    AndroidDeployTask.ABI_LISTS.put("android-extra-plugins", ",");
  }

  private final String        targetName;
  private final String        moduleName;

  /**
   * Creates an instance of {@link AndroidDeployTask}.
   *
   * @param targetName
   * @param moduleName
   */
  public AndroidDeployTask(String targetName, String moduleName) {
    this.targetName = targetName;
    this.moduleName = moduleName;
  }

  /**
   * Gets the module name.
   *
   * @param env
   */
  protected final String getTargetName() {
    return this.targetName;
  }

  protected final String getFileName(Environment env) {
    if (env.isSet(Build.PRODUCT_FILE) && env.get(Build.PRODUCT_FILE) != null) {
      return env.get(Build.PRODUCT_FILE);
    }
    return env.isSet(Build.PRODUCT_NAME) ? env.get(Build.PRODUCT_NAME) : getTargetName();
  }

  /**
   * Gets the module name.
   */
  protected final String getModuleName() {
    return this.moduleName;
  }

  @Override
  protected final void collect(List<Task> tasks, TaskContext context) {
    context.getLogger().onInfo("{} => {}", context.getEnvironment().get(Build.PRODUCT_NAME),
        context.getEnvironment().get(Build.PRODUCT_FILE));

    int buildNumber = Integer.parseInt(context.getEnvironment().get(Build.BUILDNUMBER));
    File buildPath = new File(context.getEnvironment().get(Build.BUILD_DIR), this.moduleName);
    String version = context.getEnvironment().get(Build.QT_VERSION);

    try {
      tasks.add(new PropertyTask(new AndroidManifestReplacer(buildNumber)));

      if (Version.of(version).getMajor() > 5) {

        for (String abi : context.getEnvironment().get(Build.ANDROID_ABIS).split(",")) {
          File buildDir = new File(buildPath, "android-" + abi);

          String buildFile = "android-build";
          tasks.add(new AndroidDeploy(buildDir, buildFile, false));

          String sourceFilename =
              String.format(AndroidDeployTask.SOURCE_APK, getModuleName(), abi, buildFile, buildFile);
          String targetFilename =
              String.format(AndroidDeployTask.TARGET_APK, getFileName(context.getEnvironment()), abi);
          tasks.add(new CopyTask(sourceFilename, targetFilename));
        }

        // after the per-ABI deploys: android-<abi>/android-build/libs/<abi> is now complete
        tasks.add(c -> handleDeploymentSettings(buildPath, c));
      }

      File buildDir = new File(buildPath, "android");
      String buildFile = "android-build";
      tasks.add(new AndroidDeploy(buildDir, buildFile, true));

      String sourceFilename = String.format(AndroidDeployTask.SOURCE_AAB, getModuleName(), buildFile, buildFile);
      String targetFilename = String.format(AndroidDeployTask.TARGET_AAB, getFileName(context.getEnvironment()));
      tasks.add(new CopyTask(sourceFilename, targetFilename));

    } catch (Throwable e) {
      e.printStackTrace();
    }
  }

  /**
   * Prepares the multi-ABI build of the AAB: copies the native libraries of each ABI and merges the
   * deployment settings of all ABIs. Qt writes ABI-specific records (Qt directories, plugins, extra
   * libraries) for the configured ABI only, so taking the settings of a single ABI leaves the other
   * ABIs without Qt libraries and with the plugins of the wrong ABI in libs.xml.
   */
  protected void handleDeploymentSettings(File buildPath, TaskContext context) throws IOException {
    File buildDir = new File(buildPath, "android");
    File libsDir = new File(buildDir, "android-build/libs");
    libsDir.mkdirs();

    String[] abis = context.getEnvironment().get(Build.ANDROID_ABIS).split(",");
    for (String abi : abis) {
      File sourceDir = new File(buildPath, "android-" + abi + "/android-build/libs/" + abi);
      File targetDir = new File(libsDir, abi);
      targetDir.mkdirs();

      File[] libs = sourceDir.listFiles(f -> f.getName().endsWith(".so"));
      if (libs == null || libs.length == 0) {
        throw new IOException("No native libraries found in " + sourceDir);
      }
      for (File f : libs) {
        Files.copy(f.toPath(), new File(targetDir, f.getName()).toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
    }

    Map<String, JsonObject> settings = new LinkedHashMap<>();
    for (String abi : abis) {
      File source = new File(new File(buildPath, "android-" + abi), AndroidDeployTask.DEPLOYMENT_SETTINGS);
      try (JsonReader reader =
          Json.createReader(new InputStreamReader(new FileInputStream(source), StandardCharsets.UTF_8))) {
        settings.put(abi, reader.readObject());
      }
    }

    // ABI-independent settings are taken from the first ABI; "abi" is valid for single-ABI builds only
    JsonObject first = settings.get(abis[0]);
    JsonObjectBuilder builder = Json.createObjectBuilder();
    for (String key : first.keySet()) {
      if (!"abi".equals(key) && !AndroidDeployTask.ABI_MAPS.contains(key)
          && !AndroidDeployTask.ABI_LISTS.containsKey(key)) {
        builder.add(key, first.get(key));
      }
    }

    for (String key : AndroidDeployTask.ABI_MAPS) {
      JsonObjectBuilder merged = Json.createObjectBuilder();
      boolean found = false;
      for (JsonObject json : settings.values()) {
        if (json.containsKey(key) && (json.get(key).getValueType() == JsonValue.ValueType.OBJECT)) {
          json.getJsonObject(key).forEach(merged::add);
          found = true;
        }
      }
      if (found) {
        builder.add(key, merged);
      } else if (first.containsKey(key)) {
        // single-ABI format (a plain string), valid for all ABIs
        builder.add(key, first.get(key));
      }
    }

    for (Map.Entry<String, String> entry : AndroidDeployTask.ABI_LISTS.entrySet()) {
      Set<String> values = new LinkedHashSet<>();
      for (JsonObject json : settings.values()) {
        if (json.containsKey(entry.getKey())) {
          values.addAll(Arrays.asList(json.getString(entry.getKey()).split(Pattern.quote(entry.getValue()))));
        }
      }
      values.remove("");
      if (!values.isEmpty()) {
        builder.add(entry.getKey(), String.join(entry.getValue(), values));
      }
    }

    File target = new File(buildDir, AndroidDeployTask.DEPLOYMENT_SETTINGS);
    try (JsonWriter writer =
        Json.createWriter(new OutputStreamWriter(new FileOutputStream(target), StandardCharsets.UTF_8))) {
      writer.writeObject(builder.build());
    }
  }

  /**
   * Creates a QAndroidDeploy process.
   */
  private class AndroidDeploy extends ProcessTask {

    private final File    buildDir;
    private final String  installDir;
    private final boolean enableAab;

    /**
     * @param buildDir
     */
    public AndroidDeploy(File buildDir, String installDir, boolean enableAab) {
      this.buildDir = buildDir;
      this.installDir = installDir;
      this.enableAab = enableAab;
    }

    /**
     * Get the QMake shell command.
     */
    @Override
    protected AndroidBuilder getShellBuilder(TaskContext context) {
      File qtRoot = new File(context.getEnvironment().get(Build.QT_ROOT));
      File qtHome = new File(qtRoot, context.getEnvironment().get(Build.QT_ANDROID_DEPLOY));
      String keyStoreFile = context.getEnvironment().get(Build.ANDROID_KEYSTORE);

      AndroidBuilder builder = new AndroidBuilder(this.buildDir);
      builder.setHome(qtHome);
      builder.setBuildDir(this.installDir);
      builder.setTarget(getTargetName());
      if (this.enableAab) {
        builder.enableAAB();
      }

      String targetPlatform = context.getEnvironment().get(Build.ANDROID_NDK_PLATFORM);
      if (targetPlatform != null && !targetPlatform.isEmpty()) {
        builder.setTargetPlatform(targetPlatform);
      }

      builder.setJavaHome(context.getEnvironment().get(Build.ANDROID_JAVA_HOME));
      builder.setKeyStore(new File(context.getWorkingDir(), keyStoreFile));
      builder.setAlias(context.getEnvironment().get(Build.ANDROID_KEYSTORE_ALIAS));
      builder.setPassword(context.getEnvironment().get(Build.ANDROID_KEYSTORE_PASSWORD));
      return builder;
    }
  }

  private static class AndroidManifestReplacer extends Replacer {

    private final int buildnumber;

    public AndroidManifestReplacer(int buildnumber) {
      super("Manifest.xml", "((android:versionCode)=\")([^\"]+)(\")");
      this.buildnumber = buildnumber;
    }

    @Override
    public final String getValue(String name, String value, Environment environment) {
      switch (name) {
        case "android:versionCode":
          return "" + this.buildnumber;
      }
      return value;
    }
  }

}