/*
 * Copyright (c) 2001-2021 Territorium Online Srl / TOL GmbH. All Rights Reserved.
 *
 * This file contains Original Code and/or Modifications of Original Code as defined in and that are
 * subject to the Territorium Online License Version 1.0. You may not use this file except in
 * compliance with the License. Please obtain a copy of the License at http://www.tol.info/license/
 * and read it before using this file.
 *
 * The Original Code and all software distributed under the License are distributed on an 'AS IS'
 * basis, WITHOUT WARRANTY OF ANY KIND, EITHER EXPRESS OR IMPLIED, AND TERRITORIUM ONLINE HEREBY
 * DISCLAIMS ALL SUCH WARRANTIES, INCLUDING WITHOUT LIMITATION, ANY WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE, QUIET ENJOYMENT OR NON-INFRINGEMENT. Please see the License for
 * the specific language governing rights and limitations under the License.
 */

package it.smartio.task.property;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import it.smartio.build.Build;
import it.smartio.common.env.Environment;
import it.smartio.task.product.Branding;
import it.smartio.util.Builder;
import it.smartio.util.version.Version;

/**
 * The {@link ReplacerBuilder} implements a default set of {@link Replacer}'s.
 */
public class ReplacerBuilder implements Builder<Replacer[]> {

  public static final Replacer[] DEFAULTS = { new JavaProperties(), new JavaManifest(), new AndroidManifest(),
      new IOSPList(), new MavenPOM(), new MavenPOMManifest(), new QMake(), new Qml(), new VersionReplacer(),
      new TemplateReplacer("*.md"), new SimpleStringReplacer("*.md", new String[] { "git.release" }),
      new SimpleStringReplacer("service.{bat|sh}", new String[] { "git.version" }),
      new SimpleStringReplacer("build.gradle", new String[] { Build.ANDROID_ID, Branding.ANDROID }) };

  /**
   * Builds an instance of an {@link Replacer}.
   */
  @Override
  public final Replacer[] build() {
    throw new UnsupportedOperationException();
  }


  /**
   * The {@link JavaProperties} class implements a Manifest replacer for Java.
   */
  static class JavaProperties extends Replacer {

    public JavaProperties() {
      super("version.properties", "((GIT_VERSION|GIT_BUILD|git.version)\\s+=\\s?)([^\\n]+)(\\n)");
    }

    @Override
    public final String getValue(String name, String value, Environment environment) {
      switch (name) {
        case "GIT_VERSION":
        case "git.version":
          return environment.isSet(Build.GIT_VERSION)
              ? Version.of(environment.get(Build.GIT_VERSION)).toString("0.00.0")
              : value;
        case "GIT_BUILD":
          return environment.isSet(Build.BUILDNUMBER) ? environment.get(Build.BUILDNUMBER) : value;
      }
      return value;
    }
  }

  /**
   * The {@link JavaManifest} implements a property replacer for the Java MANIFEST.MF.
   */
  static class JavaManifest extends Replacer {

    public JavaManifest() {
      super("MANIFEST.MF", "((Implementation-Version|Git-Id|Git-Date|Git-Branch):\\s?)([^\\n]+)(\\n)");
    }

    @Override
    public final String getValue(String name, String value, Environment environment) {
      System.out.println("JavaManifest.getValue: name='" + name + "' value='" + value + "'");
      String retval = null;
      switch (name) {
        case "Implementation-Version":
          if (environment.isSet(Build.GIT_VERSION)) {
            retval = Version.of(environment.get(Build.GIT_VERSION)).toString("0.00.0");
          }
          break;
        case "Git-Id":
          if (environment.isSet(Build.GIT_HASH)) {
            retval = environment.get(Build.GIT_HASH);
          }
          break;
        case "Git-Date":
          if (environment.isSet(Build.GIT_DATE)) {
            retval = environment.get(Build.GIT_DATE);
          }
          break;
        case "Git-Branch":
          if (environment.isSet(Build.GIT_BRANCH)) {
            retval = environment.get(Build.GIT_BRANCH);
          }
          break;
      }
      if (retval != null) {
        System.out.println("JavaManifest.getValue: replace for '" + name + "' ==> '" + retval + "'");
        return retval;
      }
      System.out.println("JavaManifest.getValue: replace for '" + name + "' not found, returning '" + value + "'");
      return value;
    }
  }

  /**
   * The {@link AndroidManifest} class implements a Manifest replacer for Android.
   *
   * <pre>
   *   Glt;manifest package="info.tol.fm" android:versionName="22.02.1" android:versionCode="636"&gt;
   * </pre>
   */
  static class AndroidManifest extends Replacer {

    public AndroidManifest() {
      super("Manifest.xml", "((package|android:versionName|android:versionCode)=\")([^\"]+)(\")");
    }

    @Override
    public final String getValue(String name, String value, Environment environment) {
      switch (name) {
        // #34475 "package" case is valid only for 22.10, starting from 24.04 the ANDROID_ID
        // variable is inside the build.gradle file and is handled by a specific
        // SimpleStringReplacer.
        case "package":
          return environment.isSet(Build.ANDROID_ID) ? environment.get(Build.ANDROID_ID) : value;
        case "android:versionName":
          return environment.isSet(Build.GIT_VERSION) ? Version.of(environment.get(Build.GIT_VERSION)).toString("0.0.0")
              : value;
        case "android:versionCode":
          return environment.isSet(Build.BUILDNUMBER) ? environment.get(Build.BUILDNUMBER) : value;
      }
      return value;
    }
  }
  /**
   * The {@link IOSPList} class implements a Manifest replacer for iOS.
   *
   * <pre>
   *      &lt;key&gt;CFBundleIdentifier&lt;/key&gt;
   *      &lt;string&gt;info.tol.fm&lt;/string&gt;
   *      &lt;key&gt;CFBundleShortVersionString&lt;/key&gt;
   *      &lt;string&gt;22.02&lt;/string&gt;
   *      &lt;key&gt;CFBundleVersion&lt;/key&gt;
   *      &lt;string&gt;22.02.0&lt;/string&gt;
   *
   *      &lt;dict&gt;
   *        &lt;key&gt;bundle-identifier&lt;/key&gt;
   *        &lt;string&gt;info.tol.fm&lt;/string&gt;
   *        &lt;key&gt;bundle-version&lt;/key&gt;
   *        &lt;string&gt;22.02.0&lt;/string&gt;
   *      &lt;/dict&gt;
   * </pre>
   */
  static class IOSPList extends Replacer {

    public IOSPList() {
      super("*.plist",
          "(<key>(CFBundleDisplayName|CFBundleIdentifier|CFBundleVersion|CFBundleShortVersionString|bundle-identifier|bundle-version)</key>[^<]+<string>)([^<]+)(</string>)");
    }

    @Override
    public final String getValue(String name, String value, Environment environment) {
      switch (name) {
        case "CFBundleDisplayName":
          return environment.isSet(Branding.NAME) ? environment.get(Branding.NAME) : value;
        case "CFBundleIdentifier":
        case "bundle-identifier":
          return environment.isSet(Build.IOS_EXPORT_ID) ? environment.get(Build.IOS_EXPORT_ID) : value;
        case "CFBundleShortVersionString":
          return environment.isSet(Build.GIT_VERSION) ? Version.of(environment.get(Build.GIT_VERSION)).toString("0.0.0")
              : value;
        case "CFBundleVersion":
        case "bundle-version":
          if (environment.isSet(Build.GIT_VERSION)) {
            String result = Version.of(environment.get(Build.GIT_VERSION)).toString("0.0.0");
            if (environment.isSet(Build.BUILDNUMBER)) {
              result += "." + environment.get(Build.BUILDNUMBER);
            }
            return result;
          }
      }
      return value;
    }
  }

  /**
   * The {@link MavenPOM} class implements a pom.xml replacer for finalName and warName.
   */
  static class MavenPOM extends Replacer {

    public MavenPOM() {
      super("pom.xml", "(<(finalName|warName)>.+-)(\\d+\\.\\d+\\.\\d+(?:\\+[^<]+)?)(</finalName>|</warName>)");
    }

    // <Version-Number>${git.version}</Version-Number>
    @Override
    public final String getValue(String name, String value, Environment environment) {
      switch (name) {
        case "warName":
        case "finalName":
          return environment.isSet(Build.GIT_VERSION)
              ? Version.of(environment.get(Build.GIT_VERSION)).toString("0.00.0") + "+"
                  + environment.get(Build.BUILDNUMBER)
              : value;
      }
      return value;
    }
  }
  /**
   * The {@link MavenPOMManifest} class implements a pom.xml replacer for finalName and warName.
   */
  static class MavenPOMManifest extends Replacer {

    public MavenPOMManifest() {
      super("pom.xml",
          "(<(Version-Number|Version-Id|Version-Name|Version-Date)>)([^<]+)(</(?:Version-Number|Version-Id|Version-Name|Version-Date)>)");
    }

    // <Version-Id>${git.commit.hash}</Version-Id>
    // <Version-Date>${git.commit.date}</Version-Date>
    // <Version-Name>${git.commit.branch}</Version-Name>
    // <Version-Number>${git.version}</Version-Number>
    @Override
    public final String getValue(String name, String value, Environment environment) {
      System.out.println("MavenPOMManifest.getValue: name='" + name + "'  value='" + value + "'");
      switch (name) {
        case "Version-Id":
          if (environment.isSet(Build.GIT_HASH)) {
            return environment.get(Build.GIT_HASH);
          }
          break;
        case "Version-Date":
          if (environment.isSet(Build.GIT_DATE)) {
            return environment.get(Build.GIT_DATE);
          }
          break;
        case "Version-Number":
          if (environment.isSet(Build.GIT_VERSION)) {
            return Version.of(environment.get(Build.GIT_VERSION)).toString("0.00.0");
          }
          break;
        case "Version-Name":
          if (environment.isSet(Build.GIT_BRANCH)) {
            return environment.get(Build.GIT_BRANCH);
          }
          break;
      }
      System.out.println("MavenPOMManifest.getValue: replace for '" + name + "' not found, returning '" + value + "'");
      return value;
    }
  }

  /**
   * The {@link QMake} class implements a property replacer for .pri/.pro files.
   *
   * <pre>
   *   BUILD_NUMBER = 636
   *   BUILD_VERSION = 22.2.1
   *   GIT_VERSION = 22.2.1
   * </pre>
   */
  static class QMake extends Replacer {

    private static List<String> DEFAULTS = Arrays.asList("BUILD_VERSION", "BUILD_NUMBER", "GIT_VERSION");


    private final Set<String> variables;

    public QMake() {
      this(new HashSet<>(QMake.DEFAULTS));
    }

    public QMake(Set<String> variables) {
      super("*.{pri,pro}", "((" + String.join("|", variables) + ")\\s+=\\s?)([^\\n]+)(\\n)");
      this.variables = variables;
    }

    /**
     * Get the value from the environment variable.
     *
     * @param name
     * @param value
     * @param environment
     */
    @Override
    public final String getValue(String name, String value, Environment environment) {
      return (this.variables.contains(name) && environment.isSet(name)) ? environment.get(name) : value;
    }
  }


  /**
   * The {@link Qml} class implements a Manifest replacer for Java.
   *
   * <pre>
   *   BUILD_NUMBER = 636
   *   GIT_VERSION = 22.02.1
   * </pre>
   */
  static class Qml extends Replacer {

    public Qml() {
      super("*.qml", "(\\s+(custom\\w+)\\s*\\:\\s*)(\"[^\"\\n]*\")\\s*(\\n)");
    }

    @Override
    public final String getValue(String name, String value, Environment environment) {
      switch (name) {
        case "customServer":
          return environment.isSet(Build.PRODUCT_RESOURCE) ? "\"" + environment.get(Build.PRODUCT_RESOURCE) + "\""
              : value;
        case "customModel":
          return environment.isSet(Build.PRODUCT_MODEL) ? "\"" + environment.get(Build.PRODUCT_MODEL) + "\"" : value;
        case "customOnline":
          return environment.isSet(Build.PRODUCT_OFFLINE) ? "\"OFFLINE\"" : value;
      }
      return value;
    }
  }

  /**
   * The {@link VersionReplacer} implements a property replacer for version files.
   */
  static class VersionReplacer extends Replacer {

    public VersionReplacer() {
      super("version", "((Version-Id|Version-Date|Version-Name|Version-Number|Build-Number):\\s?)(.+)(\\n)");
    }

    @Override
    public final String getValue(String name, String value, Environment environment) {
      switch (name) {
        case "Version-Id":
          return environment.isSet(Build.GIT_HASH) ? environment.get(Build.GIT_HASH) : value;
        case "Version-Date":
          return environment.isSet(Build.GIT_DATE) ? environment.get(Build.GIT_DATE) : value;
        case "Version-Number":
          return environment.isSet(Build.GIT_VERSION)
              ? Version.of(environment.get(Build.GIT_VERSION)).toString("0.00.0")
              : value;
        case "Build-Number":
          return environment.isSet(Build.BUILDNUMBER) ? environment.get(Build.BUILDNUMBER) : value;
        case "Version-Name":
          return environment.isSet(Build.GIT_BRANCH) ? environment.get(Build.GIT_BRANCH) : value;
      }
      return value;
    }
  }

  /**
   * The {@link TemplateReplacer} implements a template replacer for text files.
   */
  static class TemplateReplacer extends Replacer {

    public TemplateReplacer(String file) {
      super(file, "(\\{\\{([^}]+)(?:;[^}]+)?\\}\\})");
    }

    @Override
    public final String getValue(String template, String value, Environment environment) {
      String name = template.contains(";") ? template.substring(0, template.indexOf(';')) : template;
      String format = template.contains(";") ? template.substring(template.indexOf(';') + 1) : null;
      switch (name) {
        case "VERSION":
          if (environment.isSet(Build.GIT_VERSION)) {
            Version version = Version.of(environment.get(Build.GIT_VERSION));
            return version.toString(format == null ? "0.00" : format);
          }
          return value;
      }
      return value;
    }
  }

  /**
   * The {@link TemplateReplacer} implements a template replacer for text files.
   */
  static class SimpleStringReplacer extends Replacer {

    private final String[] variables;

    public SimpleStringReplacer(String file, String[] variables) {
      super(file, "");
      this.variables = variables;
    }

    @Override
    public final String getValue(String template, String value, Environment environment) {
      return null;
    }

    @Override
    public String replace(File file, Environment environment, ChangeSet values) throws IOException {
      // System.out.println(" file = '" + file + "'");
      String input = new String(Files.readAllBytes(file.toPath()));

      StringBuffer content = new StringBuffer();
      int offset = 0;
      int idx = 0;

      // Loop until we find a potential substitution in input string
      while (idx >= 0) {
        String name = null;
        String placeholder = null;
        // Look if in remaining part of input we have one variable to substitute
        for (int i = 0; name == null && i < variables.length; i++) {
          String variable = variables[i];
          placeholder = "${" + variable + "}";
          idx = input.indexOf(placeholder, offset);
          if (idx >= 0) {
            name = variable;
          }
        }

        // Try to replace with value from environment
        if (name != null) {
          String value = environment.isSet(name) ? environment.get(name) : null;
          String pre = input.substring(offset, idx);
          content.append(pre);
          offset = idx + (placeholder).length();
          if (value != null) {
            content.append(value);
            values.add(name, placeholder, value);
          } else {
            content.append(placeholder);
          }
        }
      }

      // Append rest of input string
      if (offset < input.length()) {
        content.append(input.substring(offset));
      }

      return content.toString();
    }

    @Override
    public String toString() {
      StringBuffer sb = new StringBuffer();
      for (String v : variables) {
        sb.append(sb.length() > 0 ? ", " : "").append(v);
      }
      return this.getClass().getSimpleName() + "  file='" + getFilePattern() + "'  variables='" + sb + "'";
    }
  }

}
