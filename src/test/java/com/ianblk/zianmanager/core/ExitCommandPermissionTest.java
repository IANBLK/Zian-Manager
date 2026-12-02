package com.ianblk.zianmanager.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExitCommandPermissionTest {
  @Test void changingToAConsoleCommandNeedsOp4() {
    assertTrue(DailyDungeonTime.exitCommandNeedsOp4("bed", "op {player}"));
    assertTrue(DailyDungeonTime.exitCommandNeedsOp4("spawn {player}", "stop {player}"));
  }

  @Test void builtInsAndUnchangedValuesNeedNothing() {
    assertFalse(DailyDungeonTime.exitCommandNeedsOp4("spawn {player}", "bed"));
    assertFalse(DailyDungeonTime.exitCommandNeedsOp4("bed", "worldspawn"));
    assertFalse(DailyDungeonTime.exitCommandNeedsOp4("spawn {player}", "spawn {player}"));
  }
}
