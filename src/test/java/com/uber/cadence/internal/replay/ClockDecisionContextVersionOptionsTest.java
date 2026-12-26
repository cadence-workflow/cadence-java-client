/*
 *  Copyright 2012-2016 Amazon.com, Inc. or its affiliates. All Rights Reserved.
 *
 *  Modifications copyright (C) 2017 Uber Technologies, Inc.
 *
 *  Licensed under the Apache License, Version 2.0 (the "License"). You may not
 *  use this file except in compliance with the License. A copy of the License is
 *  located at
 *
 *  http://aws.amazon.com/apache2.0
 *
 *  or in the "license" file accompanying this file. This file is distributed on
 *  an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 *  express or implied. See the License for the specific language governing
 *  permissions and limitations under the License.
 */

package com.uber.cadence.internal.replay;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import com.uber.cadence.converter.DataConverter;
import com.uber.cadence.converter.JsonDataConverter;
import com.uber.cadence.workflow.GetVersionOptions;
import com.uber.cadence.workflow.Workflow;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;
import org.junit.Before;
import org.junit.Test;

public class ClockDecisionContextVersionOptionsTest {

  private DecisionsHelper decisions;
  private ReplayDecider replayDecider;
  private ClockDecisionContext context;
  private final DataConverter converter = JsonDataConverter.getInstance();

  @Before
  public void setUp() {
    decisions = mock(DecisionsHelper.class);
    replayDecider = mock(ReplayDecider.class);
    Lock lock = mock(Lock.class);
    Condition condition = mock(Condition.class);

    when(replayDecider.getLock()).thenReturn(lock);
    when(lock.newCondition()).thenReturn(condition);
    when(decisions.getNextDecisionEventId()).thenReturn(1L, 2L, 3L, 4L, 5L);

    context = new ClockDecisionContext(decisions, null, replayDecider, converter);
    context.setReplaying(false);
  }

  @Test
  public void testDefaultBehaviorRecordsMaxSupported() {
    ClockDecisionContext.GetVersionResult result =
        context.getVersion("change1", converter, 1, 3, null);
    assertEquals(3, result.getVersion());
    assertTrue(result.shouldUpdateCadenceChangeVersion());
  }

  @Test
  public void testCustomVersionRecordsSpecifiedVersion() {
    GetVersionOptions options = GetVersionOptions.executeWithVersion(2);
    ClockDecisionContext.GetVersionResult result =
        context.getVersion("change1", converter, 1, 3, options);
    assertEquals(2, result.getVersion());
    assertTrue(result.shouldUpdateCadenceChangeVersion());
  }

  @Test
  public void testMinVersionRecordsMinSupported() {
    GetVersionOptions options = GetVersionOptions.executeWithMinVersion();
    ClockDecisionContext.GetVersionResult result =
        context.getVersion("change1", converter, 1, 3, options);
    assertEquals(1, result.getVersion());
    assertTrue(result.shouldUpdateCadenceChangeVersion());
  }

  @Test(expected = IllegalArgumentException.class)
  public void testCustomVersionBelowRangeThrows() {
    GetVersionOptions options = GetVersionOptions.executeWithVersion(0);
    context.getVersion("change1", converter, 1, 3, options);
  }

  @Test(expected = IllegalArgumentException.class)
  public void testCustomVersionAboveRangeThrows() {
    GetVersionOptions options = GetVersionOptions.executeWithVersion(5);
    context.getVersion("change1", converter, 1, 3, options);
  }

  @Test
  public void testCachedVersionIgnoresOptions() {
    // First call records version 3 (default, no options)
    ClockDecisionContext.GetVersionResult firstResult =
        context.getVersion("change1", converter, 1, 3, null);
    assertEquals(3, firstResult.getVersion());

    // Second call with customVersion=2 should still return 3 (cached)
    GetVersionOptions options = GetVersionOptions.executeWithVersion(2);
    ClockDecisionContext.GetVersionResult secondResult =
        context.getVersion("change1", converter, 1, 3, options);
    assertEquals(3, secondResult.getVersion());
    assertFalse(secondResult.shouldUpdateCadenceChangeVersion());
  }

  @Test
  public void testCachedVersionIgnoresMinVersionOption() {
    // First call records version 3 (default)
    context.getVersion("change1", converter, 1, 3, null);

    // Second call with useMinVersion should still return 3
    GetVersionOptions options = GetVersionOptions.executeWithMinVersion();
    ClockDecisionContext.GetVersionResult result =
        context.getVersion("change1", converter, 1, 3, options);
    assertEquals(3, result.getVersion());
    assertFalse(result.shouldUpdateCadenceChangeVersion());
  }

  @Test
  public void testDifferentChangeIdsAreIndependent() {
    // change1 uses custom version 2
    GetVersionOptions options1 = GetVersionOptions.executeWithVersion(2);
    ClockDecisionContext.GetVersionResult result1 =
        context.getVersion("change1", converter, 1, 3, options1);
    assertEquals(2, result1.getVersion());

    // change2 uses min version
    GetVersionOptions options2 = GetVersionOptions.executeWithMinVersion();
    ClockDecisionContext.GetVersionResult result2 =
        context.getVersion("change2", converter, 1, 3, options2);
    assertEquals(1, result2.getVersion());
  }

  @Test
  public void testNullOptionsUsesDefaultBehavior() {
    ClockDecisionContext.GetVersionResult result =
        context.getVersion("change1", converter, 0, 5, null);
    assertEquals(5, result.getVersion());
  }

  @Test
  public void testCustomVersionAtRangeBoundaries() {
    // Custom version equals minSupported
    GetVersionOptions optionsMin = GetVersionOptions.executeWithVersion(1);
    ClockDecisionContext.GetVersionResult resultMin =
        context.getVersion("change1", converter, 1, 3, optionsMin);
    assertEquals(1, resultMin.getVersion());

    // Custom version equals maxSupported
    GetVersionOptions optionsMax = GetVersionOptions.executeWithVersion(3);
    ClockDecisionContext.GetVersionResult resultMax =
        context.getVersion("change2", converter, 1, 3, optionsMax);
    assertEquals(3, resultMax.getVersion());
  }

  @Test
  public void testVersionTooNewThrowsVersionMismatchError() {
    // A newer worker recorded version 3.
    context.getVersion("change1", converter, 1, 3, null);

    // Code that only supports up to 2, as an old worker during a rolling deployment.
    VersionMismatchError e =
        assertThrows(
            VersionMismatchError.class, () -> context.getVersion("change1", converter, 1, 2, null));
    assertEquals(VersionMismatchError.Type.TOO_NEW, e.getType());
    assertEquals("toonew", e.getType().getTagValue());
    assertEquals("change1", e.getChangeId());
    assertEquals(3, e.getVersion());
    assertEquals(1, e.getMinSupported());
    assertEquals(2, e.getMaxSupported());
    assertEquals(
        "Version 3 of changeID change1 is not supported. Supported version is between 1 and 2.",
        e.getMessage());
  }

  @Test
  public void testVersionTooOldThrowsVersionMismatchError() {
    // Version 3 was recorded.
    context.getVersion("change1", converter, 1, 3, null);

    // Code that dropped support for versions below 4.
    VersionMismatchError e =
        assertThrows(
            VersionMismatchError.class, () -> context.getVersion("change1", converter, 4, 5, null));
    assertEquals(VersionMismatchError.Type.TOO_OLD, e.getType());
    assertEquals("tooold", e.getType().getTagValue());
    assertEquals(3, e.getVersion());
    assertEquals(
        "Version 3 of changeID change1 is not supported. Supported version is between 4 and 5.",
        e.getMessage());
  }

  @Test
  public void testDefaultVersionTooOldThrowsVersionMismatchError() {
    // Replaying a history with no marker for the change, on code that dropped the default.
    context.setReplaying(true);
    assertDefaultVersionTooOld();

    // The default version is now cached. Later calls fail the same way, in replay and after it.
    assertDefaultVersionTooOld();
    context.setReplaying(false);
    assertDefaultVersionTooOld();
  }

  @Test
  public void testDefaultVersionReturnedDuringAndAfterReplayWhenSupported() {
    context.setReplaying(true);
    assertDefaultVersionReturned();
    assertDefaultVersionReturned();
    context.setReplaying(false);
    assertDefaultVersionReturned();
  }

  @Test
  public void testCachedDefaultVersionValidatedAgainstRangeOfEachCall() {
    context.setReplaying(true);
    assertDefaultVersionReturned();
    assertDefaultVersionTooOld();
  }

  private void assertDefaultVersionReturned() {
    ClockDecisionContext.GetVersionResult result =
        context.getVersion("change1", converter, Workflow.DEFAULT_VERSION, 2, null);
    assertEquals(Workflow.DEFAULT_VERSION, result.getVersion());
    assertFalse(result.shouldUpdateCadenceChangeVersion());
  }

  private void assertDefaultVersionTooOld() {
    VersionMismatchError e =
        assertThrows(
            VersionMismatchError.class, () -> context.getVersion("change1", converter, 1, 2, null));
    assertEquals(VersionMismatchError.Type.TOO_OLD, e.getType());
    assertEquals("change1", e.getChangeId());
    assertEquals(Workflow.DEFAULT_VERSION, e.getVersion());
    assertEquals(1, e.getMinSupported());
    assertEquals(2, e.getMaxSupported());
  }

  @Test
  public void testOutOfRangeCustomVersionIgnoredWhenCached() {
    // First call records version 3 (default, maxSupported)
    context.getVersion("change1", converter, 1, 3, null);

    // Second call with customVersion=5 which is outside [1,3].
    // Should NOT throw because a cached version (3) exists and options are ignored.
    GetVersionOptions options = GetVersionOptions.executeWithVersion(5);
    ClockDecisionContext.GetVersionResult result =
        context.getVersion("change1", converter, 1, 3, options);
    assertEquals(3, result.getVersion());
  }
}
