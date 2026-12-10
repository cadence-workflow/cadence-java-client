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

package com.uber.cadence.internal.sync;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.uber.cadence.Memo;
import com.uber.cadence.SearchAttributes;
import com.uber.cadence.WorkflowExecutionStartedEventAttributes;
import com.uber.cadence.converter.JsonDataConverter;
import com.uber.cadence.internal.common.InternalUtils;
import com.uber.cadence.internal.replay.DecisionContext;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;

public class SyncDecisionContextTest {
  SyncDecisionContext context;
  DecisionContext mockDecisionContext = mock(DecisionContext.class);;

  @Before
  public void setUp() {
    this.context =
        new SyncDecisionContext(
            mockDecisionContext, JsonDataConverter.getInstance(), null, (next) -> next, null, null);
  }

  @Test
  public void testUpsertSearchAttributes() throws Throwable {
    Map<String, Object> attr = new HashMap<>();
    attr.put("CustomKeywordField", "keyword");
    SearchAttributes serializedAttr = InternalUtils.convertMapToSearchAttributes(attr);

    context.upsertSearchAttributes(attr);
    verify(mockDecisionContext, times(1))
        .upsertSearchAttributes(
            argThat(
                s ->
                    Arrays.equals(
                        s.getIndexedFields().get("CustomKeywordField"),
                        serializedAttr.getIndexedFields().get("CustomKeywordField"))));
  }

  @Test(expected = IllegalArgumentException.class)
  public void testUpsertSearchAttributesException() throws Throwable {
    Map<String, Object> attr = new HashMap<>();
    context.upsertSearchAttributes(attr);
  }

  @Test
  public void testWorkflowInfoGetMemoReturnsMemoFromStartedEvent() {
    Memo memo = new Memo();
    when(mockDecisionContext.getWorkflowExecutionStartedEventAttributes())
        .thenReturn(new WorkflowExecutionStartedEventAttributes().setMemo(memo));

    assertSame(memo, new WorkflowInfoImpl(mockDecisionContext).getMemo());
  }

  @Test
  public void testWorkflowInfoGetMemoIsNullWhenStartedEventHasNoMemo() {
    when(mockDecisionContext.getWorkflowExecutionStartedEventAttributes())
        .thenReturn(new WorkflowExecutionStartedEventAttributes());

    assertNull(new WorkflowInfoImpl(mockDecisionContext).getMemo());
  }

  @Test
  public void testWorkflowInfoGetMemoIsNullWhenStartedEventIsMissing() {
    when(mockDecisionContext.getWorkflowExecutionStartedEventAttributes()).thenReturn(null);

    assertNull(new WorkflowInfoImpl(mockDecisionContext).getMemo());
  }
}
