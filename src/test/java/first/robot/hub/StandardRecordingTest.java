package first.robot.hub;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.littletonrobotics.junction.LogTable;
import org.littletonrobotics.junction.Logger;
import org.littletonrobotics.junction.SteppedRobot;
import org.littletonrobotics.junction.wpilog.WPILOGReader;
import org.littletonrobotics.junction.wpilog.WPILOGWriter;
import org.wpilib.command2.CommandScheduler;
import org.wpilib.hardware.hal.AllianceStationID;
import org.wpilib.hardware.hal.HAL;
import org.wpilib.hardware.hal.RobotMode;
import org.wpilib.simulation.DriverStationSim;
import org.wpilib.simulation.SimHooks;

/**
 * Records the simulated robot with AdvantageKit's standard writers, as the real robot does. The
 * files stay in build/reports/testhub/standard-recordings for checking the Test Hub's importer:
 * run.wpilogxz (closed), run-powercut.wpilogxz (copied while still being written, like a robot
 * switched off), and run-plain.wpilog (uncompressed).
 */
class StandardRecordingTest {
  private static final int CYCLES_PER_PHASE =
      Integer.getInteger("frc.testHubFixtureCyclesPerPhase", 50);

  private static void phase(SteppedRobot robot, RobotMode mode, boolean enabled, double stick) {
    for (int cycle = 0; cycle < CYCLES_PER_PHASE; cycle++) {
      DriverStationSim.setRobotMode(mode);
      DriverStationSim.setEnabled(enabled);
      DriverStationSim.setJoystickAxis(0, 1, -stick);
      DriverStationSim.notifyNewData();
      SimHooks.stepTiming(0.02);
      robot.step();
    }
  }

  @Test
  void compressedPowerCutAndPlainRecordingsHoldTheSameRun() throws Exception {
    Path root =
        Path.of("build/reports/testhub/standard-recordings", UUID.randomUUID().toString())
            .toAbsolutePath();
    Path vendorLogs = Files.createDirectories(root.resolve("vendor"));
    assertTrue(HAL.initialize());
    SimHooks.pauseTiming();
    DriverStationSim.resetData();
    DriverStationSim.setDsAttached(true);
    DriverStationSim.setAllianceStationId(AllianceStationID.BLUE_1);
    DriverStationSim.setJoystickAxesMaximumIndex(0, 6);
    DriverStationSim.setSendError(false);
    Path compressed = root.resolve("run.wpilogxz");
    Path cut = root.resolve("run-powercut.wpilogxz");
    Path plain = root.resolve("run-plain.wpilog");
    Logger.addDataReceiver(new WPILOGWriter(compressed.toString()));
    Logger.addDataReceiver(new WPILOGWriter(plain.toString()));
    Logger.setVendorLogDirectory(vendorLogs.toString());
    try (var robot = new SteppedRobot()) {
      // Invented bytes, not a real Phoenix log.
      Files.write(vendorLogs.resolve("invented.hoot"), "INVENTED-NOT-A-REAL-HOOT".getBytes());
      phase(robot, RobotMode.AUTONOMOUS, false, 0.0);
      phase(robot, RobotMode.AUTONOMOUS, true, 0.0);
      phase(robot, RobotMode.TELEOPERATED, false, 0.0);
      phase(robot, RobotMode.TELEOPERATED, true, 0.5);
      // Data reaches the file about every 250 ms from the receiver thread.
      Thread.sleep(600);
      phase(robot, RobotMode.TELEOPERATED, true, 0.5);
      Thread.sleep(600);
      Files.copy(compressed, cut);
      phase(robot, RobotMode.TELEOPERATED, false, 0.0);
      Logger.end();
    } finally {
      CommandScheduler.getInstance().cancelAll();
      Logger.end();
      SimHooks.resumeTiming();
    }
    int cycles = 0;
    try (var files = Files.list(root)) {
      assertEquals(3, files.filter(Files::isRegularFile).count());
    }
    var reader = new WPILOGReader(plain.toString());
    reader.start();
    var table = new LogTable(0);
    boolean more;
    do {
      more = reader.updateTable(table);
      cycles++;
    } while (more);
    assertEquals(6 * CYCLES_PER_PHASE, cycles);
    assertTrue(table.get("SystemStats/EpochTimeValid", false));
    assertTrue(Files.size(compressed) < Files.size(plain) / 3, "Compressed log is not smaller");
    assertTrue(Files.size(cut) > 0 && Files.size(cut) < Files.size(compressed));
  }
}
