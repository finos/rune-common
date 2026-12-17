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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.regnosys.rosetta.common.serialisation.RosettaObjectMapperCreator;
import com.regnosys.rosetta.common.transform.LabelProviderResolver;
import com.rosetta.model.lib.RosettaModelObject;
import com.rosetta.model.lib.functions.LabelProvider;
import com.rosetta.model.lib.path.RosettaPath;
import com.regnosys.rosetta.common.serialisation.fix.processor.RuneFIXSerializerIssue;
import com.regnosys.rosetta.common.serialisation.fix.processor.RuneFIXSerializerProcessor;
import com.regnosys.rosetta.common.serialisation.fix.processor.RuneFIXSerializerReport;
import org.quickfixj.CharsetSupport;
import quickfix.DataDictionary;
import quickfix.Message;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Primary orchestrator for converting Rune domain models into QuickFIX/J messages and FIX-formatted strings.
 *
 * <p>Acting as the central entry point for FIX serialization, this mapper coordinates the interaction
 * between domain object traversal, message routing, and metadata validation. It enforces a strict separation
 * of concerns by delegating AST processing to the lightweight {@link RuneFIXSerializerProcessor} while
 * managing high-level configuration rules and dictionary operations natively.</p>
 *
 * <p>Core responsibilities include:</p>
 * <ul>
 *   <li><b>Routing &amp; Orchestration:</b> Dynamically resolves the appropriate FIX MsgType (Tag 35) for a given {@link RosettaModelObject} using the rules defined in the {@link RuneFIXConfiguration}.</li>
 *   <li><b>Serialization:</b> Initializes isolated processor instances to translate hierarchical domain models into flat, SOH-delimited FIX payloads or programmatic QuickFIX/J {@link Message} objects.</li>
 *   <li><b>Validation:</b> Each write operation can optionally validate the generated transactional FIX body against the application {@link DataDictionary}. Validation diagnostics are returned through {@link RuneFIXSerializerReport} and are disabled by default.
 * </li>
 * </ul>
 *
 * <p><b>Errors.</b> An attribute that cannot be mapped to FIX (no label, no tag in the dictionary, or no group
 * metadata) is recorded as an error in the {@link RuneFIXSerializerReport} and left out of the message.
 * {@link #writeValueAsFIXReport(Object, boolean)} returns that report, partial message and issues together, and
 * never throws for them. Every method that returns only the message ({@link #writeValueAsFIXMessage(Object, boolean)},
 * the {@code writeValueAsString} and {@code writeValueAsBytes} methods and the mapper's writers) throws a
 * {@link RuneFIXSerializationException} instead of returning an incomplete message. When validation is requested,
 * a validation failure is an error too.</p>
 *
 * <p><b>Jackson integration.</b> Like {@code RosettaCsvMapper}, this is an {@link ObjectMapper}, so it can be
 * used wherever one is expected. FIX is not a JSON-shaped format, so only the entry points below are
 * overridden; the rest of the {@link ObjectMapper} API still produces JSON and should not be used:</p>
 * <ul>
 *   <li>{@link #writeValueAsString(Object)} and {@link #writeValueAsBytes(Object)};</li>
 *   <li>{@link #writer()} and {@link #writerWithDefaultPrettyPrinter()}, whose writers override the same two
 *       methods. FIX has no pretty form, so both write the same message;</li>
 *   <li>{@link #readValue(String, Class)}, which throws: deserialisation is not supported yet.</li>
 * </ul>
 *
 * <p>Create one through {@link RosettaObjectMapperCreator#forFIX(RuneFIXConfiguration, DataDictionary)} or one
 * of its overloads, or {@link #createFIXMapper(RuneFIXConfiguration, DataDictionary)}.</p>
 *
 * <p><b>Usage Note:</b> The mapper is structurally immutable and thread-safe. It is designed to be instantiated on application startup and safely reused across concurrent serialization requests. Deserialization workflows ({@code readValue}) are currently stubbed pending future implementation.</p>
 */
public class RuneFIXMapper extends ObjectMapper {

    private static final long serialVersionUID = 1L;

    private final RuneFIXConfiguration config;
    private final transient DataDictionary dictionary;

    /**
     * @throws IllegalArgumentException if either argument is {@code null}
     */
    public RuneFIXMapper(RuneFIXConfiguration config, DataDictionary dictionary) {
        if (config == null) {
            throw new IllegalArgumentException("RuneFIXConfiguration is required to resolve MsgTypes. Cannot be null.");
        }
        if (dictionary == null) {
            throw new IllegalArgumentException("DataDictionary is required for FIX metadata resolution. Cannot be null.");
        }
        this.config = config;
        this.dictionary = dictionary;
    }

    protected RuneFIXMapper(RuneFIXMapper src) {
        super(src);
        this.config = src.config;
        this.dictionary = src.dictionary;
    }

    public static RuneFIXMapper createFIXMapper(RuneFIXConfiguration config, DataDictionary dictionary) {
        return (RuneFIXMapper) RosettaObjectMapperCreator.forFIX(config, dictionary).create();
    }

    @Override
    public RuneFIXMapper copy() {
        _checkInvalidCopy(RuneFIXMapper.class);
        return new RuneFIXMapper(this);
    }

    public RuneFIXConfiguration getConfiguration() {
        return config;
    }

    public DataDictionary getDataDictionary() {
        return dictionary;
    }

    /**
     * Serialises the value and returns the full report: the FIX message and any issues found. Attributes that could
     * not be mapped are left out of the message and recorded as errors; this method does not throw for them.
     *
     * @return the report, or {@code null} for a {@code null} value
     * @throws IllegalArgumentException if the value is not a rune model object, or its type has no FIX labels or
     *                                  routed MsgType
     */
    public RuneFIXSerializerReport writeValueAsFIXReport(Object value, boolean validate) {
        if (value == null) return null;
        if (!(value instanceof RosettaModelObject)) {
            throw new IllegalArgumentException("RuneFIXMapper requires a rune model object, not " + value.getClass().getName());
        }

        RosettaModelObject instance = (RosettaModelObject) value;
        Class<? extends RosettaModelObject> valueType = instance.getType();

        LabelProvider activeLabelProvider = LabelProviderResolver.fromType(valueType);
        if (activeLabelProvider == null) {
            throw new IllegalArgumentException("No FIX labels found for model type " + valueType.getName());
        }
        String msgType = config.getMsgTypeFor(valueType);
        RosettaPath rootPath = RosettaPath.valueOf(valueType.getSimpleName());

        RuneFIXSerializerProcessor processor = new RuneFIXSerializerProcessor(dictionary, activeLabelProvider, msgType);
        instance.process(rootPath, processor);
        return processor.report(validate);
    }

    public RuneFIXSerializerReport writeValueAsFIXReport(Object value) {
        return writeValueAsFIXReport(value, false);
    }

    /**
     * Serialises the value to a QuickFIX/J message.
     *
     * @return the message, or {@code null} for a {@code null} value
     * @throws RuneFIXSerializationException if the report has errors, so the message would be incomplete (or, with
     *                                       {@code validate}, would fail validation). Use
     *                                       {@link #writeValueAsFIXReport(Object, boolean)} to get the partial message
     *                                       and the issues without an exception.
     */
    public Message writeValueAsFIXMessage(Object value, boolean validate) {
        RuneFIXSerializerReport report = writeValueAsFIXReport(value, validate);
        if (report == null) {
            return null;
        }
        if (report.hasErrors()) {
            throw new RuneFIXSerializationException(errorMessage(value, report), report);
        }
        return report.getFixMessage();
    }

    public Message writeValueAsFIXMessage(Object value) {
        return writeValueAsFIXMessage(value, false);
    }

    /**
     * The FIX message as a string, or {@code null} for a {@code null} value.
     *
     * @throws RuneFIXSerializationException if the report has errors; see {@link #writeValueAsFIXMessage(Object, boolean)}
     */
    public String writeValueAsString(Object value, boolean validate) {
        Message fixMessage = writeValueAsFIXMessage(value, validate);
        return fixMessage != null ? fixMessage.toString() : null;
    }

    @Override
    public String writeValueAsString(Object value) {
        return writeValueAsString(value, false);
    }

    /**
     * The FIX message encoded in the QuickFIX/J charset ({@link CharsetSupport#getCharsetInstance()}), or
     * {@code null} for a {@code null} value.
     *
     * @throws RuneFIXSerializationException if the report has errors; see {@link #writeValueAsFIXMessage(Object, boolean)}
     */
    @Override
    public byte[] writeValueAsBytes(Object value) {
        String fix = writeValueAsString(value);
        return fix == null ? null : fix.getBytes(CharsetSupport.getCharsetInstance());
    }

    private static String errorMessage(Object value, RuneFIXSerializerReport report) {
        List<RuneFIXSerializerIssue> errors = report.getErrors();
        String typeName = ((RosettaModelObject) value).getType().getName();
        return errors.stream()
                .map(issue -> issue.getCode() + " at '" + issue.getPath() + "': " + issue.getMessage())
                .collect(Collectors.joining("\n  ",
                        "Could not serialise " + typeName + " to FIX, " + errors.size()
                                + (errors.size() == 1 ? " error" : " errors") + ":\n  ",
                        ""));
    }

    @Override
    public ObjectWriter writer() {
        return new RuneFIXObjectWriter(this, getSerializationConfig());
    }

    @Override
    public ObjectWriter writerWithDefaultPrettyPrinter() {
        return writer();
    }

    /**
     * Not supported yet: always throws, rather than parsing the content as JSON like {@link ObjectMapper}.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public <T> T readValue(String content, Class<T> valueType) {
        throw new UnsupportedOperationException("FIX to Rune deserialization is pending implementation.");
    }

    private static final class RuneFIXObjectWriter extends ObjectWriter {
        private static final long serialVersionUID = 1L;

        private final RuneFIXMapper mapper;

        RuneFIXObjectWriter(RuneFIXMapper mapper, SerializationConfig config) {
            super(mapper, config);
            this.mapper = mapper;
        }

        @Override
        public String writeValueAsString(Object value) {
            return mapper.writeValueAsString(value);
        }

        @Override
        public byte[] writeValueAsBytes(Object value) {
            return mapper.writeValueAsBytes(value);
        }
    }
}
