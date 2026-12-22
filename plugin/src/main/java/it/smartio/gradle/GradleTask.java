/**
 * 
 */

package it.smartio.gradle;

import java.io.File;
import java.io.IOException;

import org.gradle.api.DefaultTask;
import org.gradle.api.logging.Logger;

import it.smartio.common.env.Environment;
import it.smartio.common.task.Task;

/**
 * 
 */
public abstract class GradleTask extends DefaultTask {

  protected GradleTask(String description) {
    setGroup("smart.io");
    setDescription(description);
  }

  protected void exec(Task task) {
    GradleConfig config = BuildPlugin.findConfig(getProject());

    File workingDir = config.getWorkingDir();
    Environment environment = Environment.system();
    Logger logger = config.getProject().getLogger();
    logger.warn("START exec task '" + task + "'");

    try {
      environment = GradleEnvironment.parse(config, workingDir, environment);
      setVersionProperties(environment);
    } catch (Throwable e) {
      logger.error("Couldn't load environment variables!", e);
      throw new RuntimeException(e);
    } finally {
      logger.warn("WorkingDir: {}", workingDir);
      logger.warn("Environment variables:{}\n", environment.toString());
    }

    try {
      task.handle(new GradleContext(logger, workingDir, environment));
    } catch (IOException e) {
      e.printStackTrace();
    }

    logger.warn("END   exec task '" + task + "'");
  }

  // This is needed for manuals creation using Markdown
  private void setVersionProperties(Environment environment) {
    String version = null;
    String buildNr = null;
    if (environment.isSet("GIT_VERSION") && environment.get("GIT_VERSION") != null) {
      version = environment.get("GIT_VERSION");
    } else if (environment.isSet("git.version") && environment.get("git.version") != null) {
      version = environment.get("git.version");
    }
    if (environment.isSet("BUILD_NUMBER") && environment.get("BUILD_NUMBER") != null) {
      buildNr = environment.get("BUILD_NUMBER");
    } else if (environment.isSet("git.buildnumber") && environment.get("git.buildnumber") != null) {
      buildNr = environment.get("git.buildnumber");
    }
    if (version != null) {
      System.setProperty("GIT_VERSION", version);
      System.setProperty("git.version", version);
    }
    if (buildNr != null) {
      System.setProperty("BUILD_NUMBER", buildNr);
      System.setProperty("git.buildnumber", buildNr);
    }
  }
}
