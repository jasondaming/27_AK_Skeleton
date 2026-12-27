package org.littletonrobotics.junction;

import first.robot.Robot;
import org.wpilib.driverstation.RobotState;

/** Test-only access to the same AdvantageKit hooks used by LoggedRobot's main loop. */
public final class SteppedRobot extends Robot {
  public SteppedRobot() {
    super();
    markStarted();
  }

  public SteppedRobot(java.util.function.Supplier<first.robot.RobotContainer> factory) {
    super(factory);
    markStarted();
  }

  /** startCompetition() does this; until then RobotState reports mode UNKNOWN. */
  private static void markStarted() {
    RobotState.observeUserProgramStarting();
  }

  public void step() {
    Logger.periodicBeforeUser();
    try {
      loopFunc();
    } finally {
      Logger.periodicAfterUser(0, 0);
    }
  }
}
