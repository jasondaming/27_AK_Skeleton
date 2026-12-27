// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package first.robot;

import com.ctre.phoenix6.SignalLogger;
import first.robot.hub.RecordingOptions;
import first.robot.hub.RotatingLogReceiver;
import first.robot.hub.TestHubMarkers;
import first.robot.util.TestHubStatus;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import org.littletonrobotics.junction.LogFileUtil;
import org.littletonrobotics.junction.LoggedRobot;
import org.littletonrobotics.junction.Logger;
import org.littletonrobotics.junction.networktables.NT4Publisher;
import org.littletonrobotics.junction.wpilog.WPILOGReader;
import org.littletonrobotics.junction.wpilog.WPILOGWriter;
import org.wpilib.command2.Command;
import org.wpilib.command2.CommandScheduler;
import org.wpilib.networktables.NetworkTableInstance;

/**
 * The VM is configured to automatically run this class, and to call the functions corresponding to
 * each mode, as described in the TimedRobot documentation. If you change the name of this class or
 * the package after creating this project, you must also update the build.gradle file in the
 * project.
 */
public class Robot extends LoggedRobot {
  private Command autonomousCommand;
  private RobotContainer robotContainer;

  private RotatingLogReceiver testHubRecording;
  private WPILOGWriter wpilogWriter;
  private TestHubMarkers testHubMarkers;

  /** Directory for Phoenix .hoot files, which AdvantageKit copies into the active log. */
  private static final String VENDOR_LOG_DIRECTORY = "/home/systemcore/logs/";

  private final TestHubStatus hubStatus =
      new TestHubStatus(
          () -> robotContainer == null ? "unavailable" : robotContainer.getSelectedAutoName());

  RobotContainer getContainer() {
    return robotContainer;
  }

  private void addTestHubRecording(Path directory) {
    testHubRecording = new RotatingLogReceiver(directory);
    Logger.addDataReceiver(testHubRecording);
    Logger.recordMetadata(
        "TestHubRecording", Constants.currentMode.name() + "-opt-in-experimental");
  }

  public Robot() {
    this(RobotContainer::new);
  }

  /** Container injection for lifecycle simulation checks. */
  public Robot(Supplier<RobotContainer> containerFactory) {
    // Fresh build/source identity and per-execution boot metadata.
    hubStatus.recordMetadata();
    var recordingDirectory =
        RecordingOptions.directory(
            Constants.currentMode, System.getProperty("frc.testHubRecordingDir", ""));

    // Set up data receivers & replay source
    switch (Constants.currentMode) {
      case REAL:
        // Running on a real robot, log to a USB stick ("/U/logs")
        if (recordingDirectory == null) {
          wpilogWriter = new WPILOGWriter(); // "/U/logs", compressed .wpilogxz
          Logger.addDataReceiver(wpilogWriter);
          // Only with the standard writer: rotated segments repeat held values, which would
          // duplicate chunks of an embedded .hoot file.
          Logger.setVendorLogDirectory(VENDOR_LOG_DIRECTORY);
        } else {
          // Explicit experimental opt-in selects one file writer, avoiding duplicate USB writes.
          addTestHubRecording(recordingDirectory);
        }
        Logger.addDataReceiver(new NT4Publisher());
        break;

      case SIM:
        // Running a physics simulator, log to NT
        Logger.addDataReceiver(new NT4Publisher());
        if (recordingDirectory != null) {
          addTestHubRecording(recordingDirectory);
        }
        break;

      case REPLAY:
        // Replaying a log, set up replay source
        setUseTiming(false); // Run as fast as possible
        String logPath = LogFileUtil.findReplayLog();
        Logger.setReplaySource(new WPILOGReader(logPath));
        Logger.addDataReceiver(
            new WPILOGWriter(LogFileUtil.addPathSuffix(logPath, "_sim")).withNoCompression());
        break;
    }

    // Start AdvantageKit logger
    Logger.start();

    if (wpilogWriter != null) {
      SignalLogger.setPath(VENDOR_LOG_DIRECTORY);
      SignalLogger.start();
    }

    // Warn about command loop overruns at LoggedRobot's threshold (4x the loop period)
    CommandScheduler.getInstance().setPeriod(0.08);
    logActiveCommands();

    // Instantiate our RobotContainer. This will perform all our button bindings,
    // and put our autonomous chooser on the dashboard.
    robotContainer = containerFactory.get();
    testHubMarkers =
        TestHubMarkers.create(
            Constants.currentMode,
            hubStatus.robotId(),
            hubStatus.bootId(),
            Boolean.getBoolean("frc.testHubMarkersEnabled"),
            NetworkTableInstance.getDefault());
  }

  /** Records Commands/<name> as true while any command with that name is running. */
  private static void logActiveCommands() {
    Map<String, Integer> counts = new HashMap<>();
    BiConsumer<Command, Integer> update =
        (command, change) ->
            Logger.recordOutput(
                "Commands/" + command.getName(),
                counts.merge(command.getName(), change, Integer::sum) > 0);
    var scheduler = CommandScheduler.getInstance();
    scheduler.onCommandInitialize(command -> update.accept(command, 1));
    scheduler.onCommandFinish(command -> update.accept(command, -1));
    scheduler.onCommandInterrupt(command -> update.accept(command, -1));
  }

  /** USB log state for the Test Hub. "writing" means the file is open, not that it is verified. */
  private String usbWriteHealth() {
    if (wpilogWriter == null) return "unavailable";
    if (wpilogWriter.getFailedFault()) return "failed";
    return wpilogWriter.getFileFault() ? "waiting_for_usb" : "writing";
  }

  /** This function is called periodically during all modes. */
  @Override
  public void robotPeriodic() {
    // Optionally switch the thread to high priority to improve loop
    // timing (see the template project documentation for details)
    // Threads.setCurrentThreadPriority(true, 99);

    // Runs the Scheduler. This is responsible for polling buttons, adding
    // newly-scheduled commands, running already-scheduled commands, removing
    // finished or interrupted commands, and running subsystem periodic() methods.
    // This must be called from the robot's periodic block in order for anything in
    // the Command-based framework to work.
    CommandScheduler.getInstance().run();

    // Passive Test Hub status, recording health and note markers
    var health = testHubRecording == null ? null : testHubRecording.health();
    hubStatus.periodic(health == null ? null : health.activeSegmentId(), usbWriteHealth());
    testHubMarkers.periodic();
    if (health != null) { // One snapshot only; the scheduler performs no file I/O.
      Logger.recordOutput("TestHubRecording/WriteState", health.writeState());
      Logger.recordOutput("TestHubRecording/LastError", health.lastError());
      Logger.recordOutput(
          "TestHubRecording/ActiveSegmentId",
          health.activeSegmentId() == null ? "" : health.activeSegmentId());
      Logger.recordOutput("TestHubRecording/PendingDigests", health.pendingDigests());
      Logger.recordOutput("TestHubRecording/IntegrationQualified", false);
    }

    // Return to non-RT thread priority (do not modify the first argument)
    // Threads.setCurrentThreadPriority(false, 10);
  }

  /** This function is called once when the robot is disabled. */
  @Override
  public void disabledStart() {}

  /** This function is called periodically when disabled. */
  @Override
  public void disabledPeriodic() {}

  /** This autonomous runs the autonomous command selected by your {@link RobotContainer} class. */
  @Override
  public void autonomousStart() {
    autonomousCommand = robotContainer.getAutonomousCommand();

    // schedule the autonomous command (example)
    if (autonomousCommand != null) {
      CommandScheduler.getInstance().schedule(autonomousCommand);
    }
  }

  /** This function is called periodically during autonomous. */
  @Override
  public void autonomousPeriodic() {}

  /** This function is called once when teleop is enabled. */
  @Override
  public void teleopStart() {
    // This makes sure that the autonomous stops running when
    // teleop starts running. If you want the autonomous to
    // continue until interrupted by another command, remove
    // this line or comment it out.
    if (autonomousCommand != null) {
      autonomousCommand.cancel();
    }
  }

  /** This function is called periodically during operator control. */
  @Override
  public void teleopPeriodic() {}

  /** This function is called once when test mode is enabled. */
  @Override
  public void utilityStart() {
    // Cancels all running commands at the start of test mode.
    CommandScheduler.getInstance().cancelAll();
  }

  /** This function is called periodically during test mode. */
  @Override
  public void utilityPeriodic() {}

  /** This function is called once when the robot is first started up. */
  @Override
  public void simulationStart() {}

  /** This function is called periodically whilst in simulation. */
  @Override
  public void simulationPeriodic() {}

  @Override
  public void close() {
    if (testHubMarkers != null) testHubMarkers.close();
    super.close();
  }
}
