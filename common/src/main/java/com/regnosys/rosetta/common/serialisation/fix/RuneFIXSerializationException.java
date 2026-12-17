package com.regnosys.rosetta.common.serialisation.fix;

/*-
 * ==============
 * Rune Common
 * ==============
 * Copyright (C) 2018 - 2026 REGnosys
 * ==============
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * 
 *      http://www.apache.org/licenses/LICENSE-2.0
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * ==============
 */

import com.regnosys.rosetta.common.serialisation.fix.processor.RuneFIXSerializerIssue;
import com.regnosys.rosetta.common.serialisation.fix.processor.RuneFIXSerializerReport;

import java.util.List;

/**
 * Thrown when a {@link RuneFIXMapper} write method that returns only the FIX message would otherwise
 * return a message with attributes missing: the {@link RuneFIXSerializerReport} for the value has at
 * least one {@link RuneFIXSerializerIssue.Severity#ERROR error}.
 *
 * <p>The report, including the partial message and every issue, is available from {@link #getReport()}.
 * Callers that want to inspect issues without an exception should use
 * {@link RuneFIXMapper#writeValueAsFIXReport(Object, boolean)} instead, which never throws for them.</p>
 *
 * <p>This is unchecked so that the mapper's {@code writeValueAsString} and {@code writeValueAsBytes}
 * overrides, which declare no checked exception, keep their signatures.</p>
 */
public class RuneFIXSerializationException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final transient RuneFIXSerializerReport report;

    public RuneFIXSerializationException(String message, RuneFIXSerializerReport report) {
        super(message);
        this.report = report;
    }

    /**
     * The full serialisation report: the partial FIX message and all issues, warnings included.
     */
    public RuneFIXSerializerReport getReport() {
        return report;
    }

    /**
     * The issues with {@link RuneFIXSerializerIssue.Severity#ERROR} severity that caused this exception.
     */
    public List<RuneFIXSerializerIssue> getErrors() {
        return report.getErrors();
    }
}
