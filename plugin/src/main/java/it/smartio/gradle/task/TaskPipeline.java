/*
 * Copyright (c) 2001-2024 Territorium Online Srl / TOL GmbH. All Rights Reserved.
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

package it.smartio.gradle.task;

import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicReference;

import org.gradle.api.logging.LogLevel;
import org.gradle.api.logging.Logger;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.options.Option;

import it.smartio.gradle.BuildPlugin;
import it.smartio.gradle.GradleConfig;
import it.smartio.gradle.GradleTask;
import it.smartio.gradle.Pipeline;


/**
 * The {@link TaskPipeline} class.
 */
public abstract class TaskPipeline extends GradleTask {

  public TaskPipeline() {
    super("Executes a pipeline!");
  }

  @Input
  @Option(option = "job", description = "Gets the pipeline name")
  public abstract Property<String> getJob();

  @Input
  @Optional
  @Option(option = "stage", description = "Gets the stage name")
  public abstract Property<String> getStage();

  @Input
  @Optional
  @Option(option = "target", description = "Gets the target name")
  public abstract Property<String> getTarget();

  @Input
  @Optional
  @Option(option = "logLevel", description = "Gets the log level")
  public abstract Property<String> getLogLevel();

  @TaskAction
  public void process() {
    Logger logger = getProject().getLogger();

    if (!getJob().isPresent()) {
      logger.warn("Missing parameter 'task'!");
      return;
    }

    GradleConfig config = BuildPlugin.findConfig(getProject());
    if (getTarget().isPresent()) {
      logger.warn("Setting target = '" + getTarget().getOrNull() + "'");
      config.setTarget(getTarget().getOrNull());
    }
    if (getLogLevel().isPresent()) {
      boolean levelChanged = updateLogLevel(logger);
      if (levelChanged) {
        logger.warn("Setting logLevel = '" + getLogLevel().getOrNull() + "'");
        config.setLogLevel(getLogLevel().getOrNull());
      }
    }
    Pipeline pipeline = new Pipeline(config, getProject());
    pipeline.exec(getJob().get(), getStage().getOrNull());
  }

  private boolean updateLogLevel(Logger logger) {
    boolean levelChanged = false;
    try {
      Field contextField = logger.getClass().getDeclaredField("context");
      contextField.setAccessible(true);
      Object context = contextField.get(logger);
      Field levelField = context.getClass().getDeclaredField("level");
      levelField.setAccessible(true);
      String logLevel = getLogLevel().getOrNull();
      AtomicReference<LogLevel> level = null;
      if ("DEBUG".equalsIgnoreCase(logLevel)) {
        level = new AtomicReference<LogLevel>(LogLevel.DEBUG);
      } else if ("INFO".equalsIgnoreCase(logLevel)) {
        level = new AtomicReference<LogLevel>(LogLevel.INFO);
      } else if ("LIFECYCLE".equalsIgnoreCase(logLevel)) {
        level = new AtomicReference<LogLevel>(LogLevel.LIFECYCLE);
      } else if ("WARN".equalsIgnoreCase(logLevel)) {
        level = new AtomicReference<LogLevel>(LogLevel.WARN);
      } else if ("ERROR".equalsIgnoreCase(logLevel)) {
        level = new AtomicReference<LogLevel>(LogLevel.ERROR);
      } else if ("QUIET".equalsIgnoreCase(logLevel)) {
        level = new AtomicReference<LogLevel>(LogLevel.QUIET);
      }
      if (level != null) {
        levelField.set(context, level);
        levelChanged = true;
      } else {
        logger.warn("Skipper logLevel = '" + getLogLevel().getOrNull() + "'");
      }
    } catch (Exception e) {
      logger.error("Unable to set logLevel = '" + getLogLevel().getOrNull() + "': " + e);
    }
    return levelChanged;
  }
}
