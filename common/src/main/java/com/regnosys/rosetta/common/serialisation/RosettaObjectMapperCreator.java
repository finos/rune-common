package com.regnosys.rosetta.common.serialisation;

/*-
 * ==============
 * Rune Common
 * ==============
 * Copyright (C) 2018 - 2024 REGnosys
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

import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.PrettyPrinter;
import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.Module;
import com.fasterxml.jackson.databind.ser.impl.SimpleFilterProvider;
import com.fasterxml.jackson.dataformat.csv.CsvMapper;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import com.fasterxml.jackson.dataformat.xml.util.DefaultXmlPrettyPrinter;
import com.fasterxml.jackson.datatype.guava.GuavaModule;
import com.regnosys.rosetta.common.serialisation.xml.RosettaXmlMapper;
import com.fasterxml.jackson.datatype.jdk8.Jdk8Module;
import com.fasterxml.jackson.datatype.joda.JodaModule;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fasterxml.jackson.module.paramnames.ParameterNamesModule;
import com.rosetta.model.lib.functions.LabelProvider;
import com.regnosys.rosetta.common.serialisation.csv.config.RosettaCSVConfiguration;
import com.regnosys.rosetta.common.serialisation.fix.RuneFIXConfiguration;
import com.regnosys.rosetta.common.serialisation.fix.RuneFIXMapper;
import com.regnosys.rosetta.common.serialisation.mixin.*;
import com.regnosys.rosetta.common.serialisation.mixin.legacy.LegacyGlobalKeyFieldsMixIn;
import com.regnosys.rosetta.common.serialisation.mixin.legacy.LegacyKeyMixIn;
import com.regnosys.rosetta.common.serialisation.mixin.legacy.LegacyReferenceMixIn;
import com.regnosys.rosetta.common.serialisation.xml.RosettaXMLModule;
import com.regnosys.rosetta.common.serialisation.xml.config.RosettaXMLConfiguration;
import com.regnosys.rosetta.common.serialisation.xml.serialization.RosettaSerialiserFactory;
import com.rosetta.model.lib.meta.GlobalKeyFields;
import com.rosetta.model.lib.meta.Key;
import com.rosetta.model.lib.meta.Reference;
import com.rosetta.model.lib.meta.ReferenceWithMeta;
import quickfix.ConfigError;
import quickfix.DataDictionary;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;

/**
 * A lazy-loading holder that returns a pre-configured {@link ObjectMapper} that serves as the default when
 * serialising/deserializing Rosetta Model Objects.
 */
public class RosettaObjectMapperCreator implements ObjectMapperCreator {

    private final Module rosettaModule;
    private final ObjectMapper baseMapper;

    /**
     * If the supportNativeEnumValue is set to true, then the Logical Model enumerations will be used to
     * read and write the enums rather than the Java enum names which are upper case by convention.
     */
    public RosettaObjectMapperCreator(Module rosettaModule, ObjectMapper baseMapper) {
        this.rosettaModule = rosettaModule;
        this.baseMapper = baseMapper;
    }

    public static RosettaObjectMapperCreator forJSON() {
        boolean supportRosettaEnumValue = true;
        ObjectMapper base = new ObjectMapper().registerModule(new DeclarationOrderModule());
        return new RosettaObjectMapperCreator(new RosettaJSONModule(supportRosettaEnumValue), base);
    }

    public static RosettaObjectMapperCreator forXML(RosettaXMLConfiguration config, ClassLoader classLoader) {
        boolean supportRosettaEnumValue = true;

        // See issue https://github.com/FasterXML/jackson-dataformat-xml/issues/678
        RosettaXmlMapper baseXML = new RosettaXmlMapper(config, classLoader);
        baseXML.setSerializerFactory(RosettaSerialiserFactory.INSTANCE);

        ObjectMapper base = new XmlMapper.Builder(baseXML)
                .defaultUseWrapper(false) // TODO: enable default wrapping after this issue is resolved: https://github.com/FasterXML/jackson-databind/issues/4595
                .build();
        return new RosettaObjectMapperCreator(new RosettaXMLModule(base, config, supportRosettaEnumValue, classLoader), base);
    }

    public static RosettaObjectMapperCreator forXML(RosettaXMLConfiguration config) {
        return forXML(config, RosettaObjectMapperCreator.class.getClassLoader());
    }

    public static RosettaObjectMapperCreator forXML(InputStream configInputStream, ClassLoader classLoader) throws IOException {
        final RosettaXMLConfiguration config = RosettaXMLConfiguration.load(configInputStream);
        return forXML(config, classLoader);
    }

    public static RosettaObjectMapperCreator forXML(InputStream configInputStream) throws IOException {
        return forXML(configInputStream, RosettaObjectMapperCreator.class.getClassLoader());
    }

    public static RosettaObjectMapperCreator forXML() {
        return forXML(new RosettaXMLConfiguration(Collections.emptyMap()), RosettaObjectMapperCreator.class.getClassLoader());
    }

    public static RosettaObjectMapperCreator forCSV(RosettaCSVConfiguration config, LabelProvider labelProvider) {
        RosettaCsvMapper csvMapper = new RosettaCsvMapper(config, labelProvider);
        return new RosettaObjectMapperCreator(new RosettaJSONModule(true), csvMapper);
    }

    public static RosettaObjectMapperCreator forCSV(RosettaCSVConfiguration config) {
        return forCSV(config, null);
    }

    public static RosettaObjectMapperCreator forCSV(InputStream configInputStream, LabelProvider labelProvider) throws IOException {
        RosettaCSVConfiguration config = RosettaCSVConfiguration.load(configInputStream);
        return forCSV(config, labelProvider);
    }

    public static RosettaObjectMapperCreator forCSV(InputStream configInputStream) throws IOException {
        return forCSV(configInputStream, null);
    }

    /**
     * Compatibility shim for the pre-configuration signature: equivalent to
     * {@code forCSV(RosettaCSVConfiguration.EMPTY)}.
     */
    public static RosettaObjectMapperCreator forCSV() {
        RosettaCsvMapper csvMapper = new RosettaCsvMapper();
        return new RosettaObjectMapperCreator(new RosettaJSONModule(true), csvMapper);
    }

    /**
     * Compatibility shim for the pre-configuration signature: {@code headerStyle} is derived from
     * whether {@code labelProvider} is {@code null}, via {@link RosettaCsvMapper#RosettaCsvMapper(LabelProvider)}.
     */
    public static RosettaObjectMapperCreator forCSV(LabelProvider labelProvider) {
        RosettaCsvMapper csvMapper = new RosettaCsvMapper(labelProvider);
        return new RosettaObjectMapperCreator(new RosettaJSONModule(true), csvMapper);
    }

    public static RosettaObjectMapperCreator forFIX(RuneFIXConfiguration config, DataDictionary dictionary) {
        RuneFIXMapper fixMapper = new RuneFIXMapper(config, dictionary);
        return new RosettaObjectMapperCreator(new RosettaJSONModule(true), fixMapper);
    }

    /**
     * Loads the application {@link DataDictionary} from {@link RuneFIXConfiguration#getDictionaryPath()} through
     * {@code classLoader}.
     *
     * @throws IOException if the dictionary is not found, or is not a valid QuickFIX/J dictionary
     */
    public static RosettaObjectMapperCreator forFIX(RuneFIXConfiguration config, ClassLoader classLoader) throws IOException {
        return forFIX(config, loadFIXDictionary(config.getDictionaryPath(), classLoader));
    }

    public static RosettaObjectMapperCreator forFIX(RuneFIXConfiguration config) throws IOException {
        return forFIX(config, RosettaObjectMapperCreator.class.getClassLoader());
    }

    public static RosettaObjectMapperCreator forFIX(InputStream configInputStream, ClassLoader classLoader) throws IOException {
        RuneFIXConfiguration config = RuneFIXConfiguration.load(configInputStream);
        return forFIX(config, classLoader);
    }

    public static RosettaObjectMapperCreator forFIX(InputStream configInputStream) throws IOException {
        return forFIX(configInputStream, RosettaObjectMapperCreator.class.getClassLoader());
    }

    private static DataDictionary loadFIXDictionary(String dictionaryPath, ClassLoader classLoader) throws IOException {
        try (InputStream dictionaryXml = classLoader.getResourceAsStream(dictionaryPath)) {
            if (dictionaryXml == null) {
                throw new FileNotFoundException("FIX DataDictionary not found on the classpath: " + dictionaryPath);
            }
            return new DataDictionary(dictionaryXml);
        } catch (ConfigError e) {
            throw new IOException("Invalid FIX DataDictionary " + dictionaryPath + ": " + e.getMessage(), e);
        }
    }

    @Override
    public ObjectMapper create() {
        ObjectMapper mapper = baseMapper
                .registerModule(new GuavaModule())
                .registerModule(new JodaModule())
                .registerModule(new ParameterNamesModule())
                .registerModule(new Jdk8Module())
                .registerModule(new JavaTimeModule())
                .registerModule(new RosettaDateModule())
                .registerModule(rosettaModule)
                .setSerializationInclusion(serializationInclusion(baseMapper))
                .configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false)
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
                .configure(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS, true)
                .configure(SerializationFeature.WRITE_DATES_WITH_CONTEXT_TIME_ZONE, false)
                .configure(DeserializationFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE, false)
                .enable(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN)
                //The next two lines add in a filter that excludes the value from a serialised ReferenceWith object if the reference is set
                //the tests for these are in the rosetta-translate project where we have actual rosettaObjects to play with
                .setFilterProvider(new SimpleFilterProvider().addFilter("ReferenceFilter", new ReferenceFilter()))
                .addMixIn(ReferenceWithMeta.class, ReferenceWithMetaMixIn.class)
                //These are needed to support POJOs that were created before the RosettaAttribute annotations were created.
                .addMixIn(GlobalKeyFields.class, LegacyGlobalKeyFieldsMixIn.class)
                .addMixIn(Key.class, LegacyKeyMixIn.class)
                .addMixIn(Reference.class, LegacyReferenceMixIn.class)

                .setVisibility(PropertyAccessor.ALL, Visibility.PUBLIC_ONLY);

        PrettyPrinter prettyPrinter = platformIndependentPrettyPrinter(mapper);
        if (prettyPrinter != null) {
            mapper.setDefaultPrettyPrinter(prettyPrinter);
        }
        return mapper;
    }

    /**
     * {@code ALWAYS} for CSV, {@code NON_EMPTY} for every other format.
     *
     * <p>CSV is the one format whose columns are fixed by a schema rather than by which properties a value
     * happens to have, so an absent attribute must reach the generator <b>as a null</b> for the schema's
     * null value — {@code RosettaCSVConfiguration}'s {@code nullToken} — to be written into its column.
     * {@code NON_EMPTY} omits the property instead, and jackson's {@code CsvGenerator} then leaves the
     * column empty: under {@code nullToken="N/A"} that gives {@code abc,} rather than {@code abc,N/A}, a
     * file this mapper's own reader misreads as the empty string. Every other format drops an absent
     * property from the document entirely, which is what {@code NON_EMPTY} is for.</p>
     */
    private static JsonInclude.Include serializationInclusion(ObjectMapper mapper) {
        return mapper instanceof CsvMapper ? JsonInclude.Include.ALWAYS : JsonInclude.Include.NON_EMPTY;
    }

    /**
     * Jackson's default pretty printers separate lines with the platform line separator.
     * Serialised documents are stored and compared across operating systems, so pretty
     * printing always uses "\n". CSV is left alone: its line separator comes from the
     * {@code CsvSchema}, which already defaults to "\n".
     */
    private static PrettyPrinter platformIndependentPrettyPrinter(ObjectMapper mapper) {
        if (mapper instanceof CsvMapper) {
            return null;
        }
        if (mapper instanceof XmlMapper) {
            return new DefaultXmlPrettyPrinter().withCustomNewLine("\n");
        }
        return new DefaultPrettyPrinter().withObjectIndenter(new DefaultIndenter("  ", "\n"));
    }
}
