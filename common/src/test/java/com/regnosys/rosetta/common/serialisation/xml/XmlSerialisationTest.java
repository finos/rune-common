package com.regnosys.rosetta.common.serialisation.xml;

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

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.google.common.io.Resources;
import com.regnosys.rosetta.common.serialisation.RosettaObjectMapperCreator;
import com.regnosys.rosetta.common.serialisation.xml.config.AttributeXMLConfiguration;
import com.regnosys.rosetta.common.serialisation.xml.config.RosettaXMLConfiguration;
import com.regnosys.rosetta.common.serialisation.xml.config.TypeXMLConfiguration;
import com.rosetta.model.lib.ModelSymbolId;
import com.rosetta.model.lib.records.Date;
import com.rosetta.test.*;
import com.rosetta.util.DottedPath;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.math.BigDecimal;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class XmlSerialisationTest {
    private static final String XSD_SCHEMA = "/serialisation/xml/schema/extension-schema.xsd";
    private static final String XML_TEST_RESOURCES = "serialisation/xml/";

    private final Validator xsdValidator;
    private final ObjectMapper xmlMapper;
    private final URL configUrl;

    public XmlSerialisationTest() throws SAXException, IOException {
        URL schemaFile = XmlSerialisationTest.class.getResource(XSD_SCHEMA);
        SchemaFactory schemaFactory = SchemaFactory
                .newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
        Schema schema = schemaFactory.newSchema(schemaFile);
        xsdValidator = schema.newValidator();

        // Create an XML mapper with the generated XML configuration based on the XSD schema
        configUrl = Resources.getResource(XML_TEST_RESOURCES + "xml-config/extension-schema-xml-config.json");
        try (InputStream inputStream = configUrl.openStream()) {
            xmlMapper = RosettaObjectMapperCreator.forXML(inputStream).create();
        }
    }

    @Test
    public void testDocumentSerialisation() throws SAXException, IOException {
        // Construct a Document object
        Foo foo = Foo.builder().setXmlValue("My value").addAttr1("Foo").addAttr1("Bar").build();
        Measure measure = Measure.builder().setUnit(UnitEnum.METER).setValue(BigDecimal.ONE).build();
        TopLevel document = TopLevel.builder().setAttr(foo).setValue(measure).build();

        // Test serialisation
        String licenseHeader = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/license-header.xml"), StandardCharsets.UTF_8);
        ObjectWriter xmlWriter = xmlMapper
                .writerWithDefaultPrettyPrinter()
                .withAttribute("schemaLocation", "urn:my.schema ../schema/schema.xsd");
        String actualXML = licenseHeader + xmlWriter.writeValueAsString(document);
        String expectedXML = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/document.xml"), StandardCharsets.UTF_8);
        assertEquals(expectedXML, actualXML);

        // Test serialised document matches the XSD schema
        xsdValidator.validate(new StreamSource(new ByteArrayInputStream(actualXML.getBytes(StandardCharsets.UTF_8))));

        // Test deserialisaton
        TopLevel actual = xmlMapper.readValue(expectedXML, TopLevel.class);
        assertEquals(document, actual);
    }

    @Test
    public void testTopLevelXsdExtensionSerialisation() throws SAXException, IOException {
        // Construct a Document object
        Foo foo = Foo.builder().setXmlValue("My value").addAttr1("Foo").addAttr1("Bar").build();
        Measure measure = Measure.builder().setUnit(UnitEnum.METER).setValue(BigDecimal.ONE).build();
        Document document = TopLevelExtension.builder().setAttr(foo).setValue(measure).setDocumentExtensionAttr("Document Extension Attribute Value").build();

        // Test serialisation
        String licenseHeader = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/license-header.xml"), StandardCharsets.UTF_8);
        ObjectWriter xmlWriter = xmlMapper
                .writerWithDefaultPrettyPrinter()
                .withAttribute("schemaLocation", "urn:my.schema ../schema/schema.xsd");
        String actualXML = licenseHeader + xmlWriter.writeValueAsString(document);
        String expectedXML = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/extended-top-level-document.xml"), StandardCharsets.UTF_8);
        assertEquals(expectedXML, actualXML);

        // Test serialised document matches the XSD schema
        xsdValidator.validate(new StreamSource(new ByteArrayInputStream(actualXML.getBytes(StandardCharsets.UTF_8))));

        // Test TopLevelExtension is a type of DocumentExtension which is what we need to deserialize to
        Document actual = xmlMapper.readValue(expectedXML, Document.class);

        assertEquals(document, actual);
    }

    @Test
    public void testTopLevelDeserialisationPrunesEmpty() throws IOException {
        String xml = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/top-level-prune.xml"), StandardCharsets.UTF_8);

        TopLevel actual = xmlMapper.readValue(xml, TopLevel.class);
        
        assertEquals(BigDecimal.ONE, actual.getValue().getValue());
        assertEquals(UnitEnum.METER, actual.getValue().getUnit());
        // empty Attr object should have been pruned
        assertNull(actual.getAttr());
    }

    @Test
    public void testTimeSerialisation() throws JsonProcessingException {
        // Construct a TimeContainer object
        TimeContainer timeContainer = TimeContainer.builder().setTimeValue(LocalTime.of(1, 23, 45)).build();

        // Test serialisation
        String actualXML = xmlMapper.writeValueAsString(timeContainer);
        String expectedXML = "<TimeContainer><timeValue>01:23:45Z</timeValue></TimeContainer>";
        assertEquals(expectedXML, actualXML);

        // Test deserialisation
        TimeContainer actual = xmlMapper.readValue(expectedXML, TimeContainer.class);
        assertEquals(timeContainer, actual);
    }

    @Test
    public void testTimeDeserialisationWithoutTimezone() throws JsonProcessingException {
        TimeContainer expected = TimeContainer.builder().setTimeValue(LocalTime.of(1, 23, 45)).build();
        String xml = "<TimeContainer><timeValue>01:23:45</timeValue></TimeContainer>";

        // Test deserialisation
        TimeContainer actual = xmlMapper.readValue(xml, TimeContainer.class);
        assertEquals(expected, actual);
    }

    @Test
    public void testTimeDeserialisationWithTimeOffset() throws JsonProcessingException {
        TimeContainer expected = TimeContainer.builder().setTimeValue(LocalTime.of(1, 23, 45)).build();
        String xml = "<TimeContainer><timeValue>03:23:45+02:00</timeValue></TimeContainer>";

        // Test deserialisation
        TimeContainer actual = xmlMapper.readValue(xml, TimeContainer.class);
        assertEquals(expected, actual);
    }

    @Test
    public void testDateAttributeDeserialisationOnConfiguredRootElement() throws JsonProcessingException {
        DateAttributeContainer expected = DateAttributeContainer.builder()
                .setTradeDate(Date.of(2026, 5, 9))
                .build();
        String xml = "<DateAttributeContainer TradeDate=\"2026-05-09\"/>";

        DateAttributeContainer actual = xmlMapper.readValue(xml, DateAttributeContainer.class);

        assertEquals(expected, actual);
    }

    @Test
    public void testListValueSerialisation() throws JsonProcessingException {
        ListValueContainer container = ListValueContainer.builder()
                .addUnits(UnitEnum.METER).addUnits(UnitEnum.KILOGRAM)
                .addCodes("A").addCodes("B")
                .addAmounts(new BigDecimal("1.5")).addAmounts(new BigDecimal("2"))
                .build();

        String actualXML = xmlMapper.writeValueAsString(container);
        String expectedXML = "<ListValueContainer Units=\"Meter Kilogram\" Codes=\"A B\"><Amounts>1.5 2</Amounts></ListValueContainer>";
        assertEquals(expectedXML, actualXML);

        ListValueContainer actual = xmlMapper.readValue(expectedXML, ListValueContainer.class);
        assertEquals(container, actual);
    }

    @Test
    public void testListValueDeserialisationSplitsOnAnyWhitespace() throws JsonProcessingException {
        ListValueContainer expected = ListValueContainer.builder()
                .addCodes("A").addCodes("B").addCodes("C")
                .addUnits(UnitEnum.KILOGRAM)
                .build();
        String xml = "<ListValueContainer Units=\"Kilogram\" Codes=\"  A \tB\n C \"/>";

        ListValueContainer actual = xmlMapper.readValue(xml, ListValueContainer.class);

        assertEquals(expected, actual);
    }

    @Test
    public void testEmptyListValueIsOmitted() throws JsonProcessingException {
        ListValueContainer container = ListValueContainer.builder().addCodes("A").build();

        assertEquals("<ListValueContainer Codes=\"A\"/>", xmlMapper.writeValueAsString(container));
        assertEquals(container, xmlMapper.readValue("<ListValueContainer Codes=\"A\" Units=\"\"/>", ListValueContainer.class));
    }

    @Test
    public void testEmptyListValueElementIsEmpty() throws JsonProcessingException {
        ListValueContainer expected = ListValueContainer.builder().addCodes("A").build();

        assertEquals(expected, xmlMapper.readValue("<ListValueContainer Codes=\"A\"><Amounts/></ListValueContainer>", ListValueContainer.class));
    }

    @Test
    public void testEmptyListValueItemFails() {
        ListValueContainer container = ListValueContainer.builder().addCodes("A").addCodes("").build();

        JsonProcessingException e = assertThrows(JsonProcessingException.class,
                () -> xmlMapper.writeValueAsString(container));
        assertTrue(e.getMessage().contains("'Codes'") && e.getMessage().contains("item ''"), e.getMessage());
    }

    @Test
    public void testListValueItemContainingWhitespaceFails() {
        ListValueContainer container = ListValueContainer.builder().addCodes("A B").addCodes("C").build();

        JsonProcessingException e = assertThrows(JsonProcessingException.class,
                () -> xmlMapper.writeValueAsString(container));
        assertTrue(e.getMessage().contains("'Codes'") && e.getMessage().contains("item 'A B'"), e.getMessage());
    }

    @Test
    public void testListValueItemContainingTabOrNewlineFails() {
        for (String code : Arrays.asList("A\tB", "A\nB", " A")) {
            ListValueContainer container = ListValueContainer.builder().addCodes(code).build();

            assertThrows(JsonProcessingException.class, () -> xmlMapper.writeValueAsString(container), code);
        }
    }

    @Test
    public void testRepeatedListValueElementFails() {
        String xml = "<ListValueContainer><Amounts>1</Amounts><Amounts>2</Amounts></ListValueContainer>";

        JsonProcessingException e = assertThrows(JsonProcessingException.class,
                () -> xmlMapper.readValue(xml, ListValueContainer.class));
        assertTrue(e.getMessage().contains("more than once"), e.getMessage());
    }

    @Test
    public void testListValueOnSingleCardinalityAttributeFails() throws IOException {
        String config = "{ \"com.rosetta.test.DateAttributeContainer\" : { \"xmlElementName\" : \"DateAttributeContainer\", "
                + "\"attributes\" : { \"tradeDate\" : { \"xmlName\" : \"TradeDate\", \"xmlRepresentation\" : \"ATTRIBUTE\", \"xmlList\" : true } } } }";
        ObjectMapper mapper = RosettaObjectMapperCreator.forXML(new ByteArrayInputStream(config.getBytes(StandardCharsets.UTF_8))).create();

        JsonProcessingException e = assertThrows(JsonProcessingException.class,
                () -> mapper.readValue("<DateAttributeContainer TradeDate=\"2026-05-09\"/>", DateAttributeContainer.class));
        assertTrue(e.getMessage().contains("xmlList"), e.getMessage());
    }

    @Test
    public void testZonedDateTimeWithUnknownTimezoneDeserialisation() throws JsonProcessingException {
        ZonedDateTime expected = ZonedDateTime.of(2006, 4, 2, 15, 38, 0, 0, ZoneId.of("Unknown"));
        String xml = "<ZonedDateTime>2006-04-02T15:38:00</ZonedDateTime>";

        // Test deserialisation
        ZonedDateTime actual = xmlMapper.readValue(xml, ZonedDateTime.class);
        assertEquals(expected, actual);
    }

    @Test
    public void testZonedDateTimeWithUnknownTimezoneSerialisation() throws JsonProcessingException {
        String expected = "<ZonedDateTime>2006-04-02T15:38:00</ZonedDateTime>";
        ZonedDateTime value = ZonedDateTime.of(2006, 4, 2, 15, 38, 0, 0, ZoneId.of("Unknown"));

        // Test serialisation
        String actual = xmlMapper.writeValueAsString(value);
        assertEquals(expected, actual);
    }

    @Test
    public void testZonedDateTimeWithUnknowTimeAndUnknownTimezoneDeserialisation() throws JsonProcessingException {
        ZonedDateTime expected = ZonedDateTime.of(2006, 4, 2, 0, 0, 0, 0, ZoneId.of("Unknown"));
        String xml = "<ZonedDateTime>2006-04-02</ZonedDateTime>";

        // Test deserialisation
        ZonedDateTime actual = xmlMapper.readValue(xml, ZonedDateTime.class);
        assertEquals(expected, actual);
    }

    @Test
    public void testZonedDateTimeWithUnknowTimeAndZuluTimezoneDeserialisation() throws JsonProcessingException {
        ZonedDateTime expected = ZonedDateTime.of(2006, 4, 2, 0, 0, 0, 0, ZoneId.of("Z"));
        String xml = "<ZonedDateTime>2006-04-02Z</ZonedDateTime>";

        // Test deserialisation
        ZonedDateTime actual = xmlMapper.readValue(xml, ZonedDateTime.class);
        assertEquals(expected, actual);
    }

    @Test
    public void testZonedDateTimeWithUnknowTimeAndStandardOffsetTimezoneDeserialisation() throws JsonProcessingException {
        ZonedDateTime expected = ZonedDateTime.of(2006, 4, 2, 0, 0, 0, 0, ZoneId.of("+01:00"));
        String xml = "<ZonedDateTime>2006-04-02+01:00</ZonedDateTime>";

        // Test deserialisation
        ZonedDateTime actual = xmlMapper.readValue(xml, ZonedDateTime.class);
        assertEquals(expected, actual);
    }

    @Test
    public void testZonedDateTimeWithUnknowTimeAndCompactOffsetTimezoneDeserialisation() throws JsonProcessingException {
        ZonedDateTime expected = ZonedDateTime.of(2006, 4, 2, 0, 0, 0, 0, ZoneId.of("+0100"));
        String xml = "<ZonedDateTime>2006-04-02+0100</ZonedDateTime>";

        // Test deserialisation
        ZonedDateTime actual = xmlMapper.readValue(xml, ZonedDateTime.class);
        assertEquals(expected, actual);
    }

    @Test
    public void testZonedDateTimeWithUnknowTimeAndShortOffsetTimezoneDeserialisation() throws JsonProcessingException {
        ZonedDateTime expected = ZonedDateTime.of(2006, 4, 2, 0, 0, 0, 0, ZoneId.of("+01"));
        String xml = "<ZonedDateTime>2006-04-02+01</ZonedDateTime>";

        // Test deserialisation
        ZonedDateTime actual = xmlMapper.readValue(xml, ZonedDateTime.class);
        assertEquals(expected, actual);
    }

    @Test
    public void testElementNamedTypeDeserialisation() throws IOException {
        TypeWithTypeElement t = TypeWithTypeElement.builder()
                .setFirstElement("first")
                .setType("My type")
                .build();

        String licenseHeader = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/license-header.xml"), StandardCharsets.UTF_8);
        // Test serialisation
        String actualXML = licenseHeader + xmlMapper
                .writerWithDefaultPrettyPrinter()
                .writeValueAsString(t);
        String expectedXML = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/element-named-type.xml"), StandardCharsets.UTF_8);
        assertEquals(expectedXML, actualXML);

        // Test deserialisation
        TypeWithTypeElement actual = xmlMapper.readValue(expectedXML, TypeWithTypeElement.class);
        assertEquals(t, actual);
    }

    @Test
    public void testMultiCardinalitySerialisation() throws IOException {
        // Construct a MultiCardinality object
        MulticardinalityContainer multicardinalityContainer = MulticardinalityContainer.builder()
                .addFoo(Foo.builder().setXmlValue("foo1").addAttr1("Foo").addAttr1("Bar").build())
                .addFoo(Foo.builder().setXmlValue("foo2").addAttr1("Qux").build())
                .build();

        String licenseHeader = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/license-header.xml"), StandardCharsets.UTF_8);
        // Test serialisation
        String actualXML = licenseHeader + xmlMapper
                .writerWithDefaultPrettyPrinter()
                .writeValueAsString(multicardinalityContainer);
        String expectedXML = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/multicardinality-container.xml"), StandardCharsets.UTF_8);
        assertEquals(expectedXML, actualXML);

        // Test deserialisation
        MulticardinalityContainer actual = xmlMapper.readValue(expectedXML, MulticardinalityContainer.class);
        assertEquals(multicardinalityContainer, actual);
    }

    @Test
    @Disabled // TODO
    public void testNestedContainerSerialisation() throws IOException {
        // Construct a MultiCardinality object
        NestedContainer nestedContainer = NestedContainer.builder()
                .setNestedContainerSequence0(NestedContainerSequence0.builder().setA(0).setB(1).build())
                .addNestedContainerSequence1(NestedContainerSequence1.builder().setC(2).setD(3).build())
                .addNestedContainerSequence1(NestedContainerSequence1.builder().setC(4).setD(5).build())
                .build();

        String licenseHeader = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/license-header.xml"), StandardCharsets.UTF_8);
        // Test serialisation
        String actualXML = licenseHeader + xmlMapper
                .writerWithDefaultPrettyPrinter()
                .writeValueAsString(nestedContainer);
        String expectedXML = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/nested-container.xml"), StandardCharsets.UTF_8);
        assertEquals(expectedXML, actualXML);

        // Test deserialisation
        NestedContainer actual = xmlMapper.readValue(expectedXML, NestedContainer.class);
        assertEquals(nestedContainer, actual);
    }

    @Test
    public void testPolymorphicDeserialisation() throws IOException {
        String input = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "input/polymorphic.xml"), StandardCharsets.UTF_8);

        // Test deserialisation
        AnimalContainer actual = xmlMapper.readValue(input, AnimalContainer.class);

        AnimalContainer expected = AnimalContainer.builder()
                .setAnimal(Snake.builder().setName("Snakee")
                        .setSnakeModel(SnakeModel.builder()
                                .setDeadliness(SnakeDeadlinessEnum.DEADLY))).build();

        assertEquals(expected, actual);
    }

    @Test
    public void testPolymorphicReplacementDeserialisation() throws IOException {
        String input = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "input/polymorphic-replacement.xml"), StandardCharsets.UTF_8);

        // Test deserialisation
        AnimalContainer actual = xmlMapper.readValue(input, AnimalContainer.class);

        AnimalContainer expected = AnimalContainer.builder()
                .setAnimal(com.rosetta.extension.test.Snake.builder().setName("Snakee")
                                .setSnakeExtensionModel(SnakeExtensionModel.builder().setDeadliness("MostlyHarmless"))
                        ).build();

        assertEquals(expected, actual);
    }

    @Test
    public void testXsiTypeSelectsSubtypeOfDeclaredType() throws IOException, SAXException {
        String input = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "input/xsi-type.xml"), StandardCharsets.UTF_8);
        xsdValidator.validate(new StreamSource(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8))));

        ShapeContainer actual = xmlMapper.readValue(input, ShapeContainer.class);

        // `shape` is declared as `Shape`. The first two elements select a subtype with xsi:type, one from
        // the same namespace (unprefixed, so resolved against the default namespace) and one from the
        // extension namespace. The third has no xsi:type, so it stays a `Shape`.
        ShapeContainer expected = ShapeContainer.builder()
                .addShape(Circle.builder().setColour("red").setRadius(new BigDecimal("2")))
                .addShape(com.rosetta.extension.test.Square.builder().setColour("blue").setSide(new BigDecimal("3")))
                .addShape(Shape.builder().setColour("green"))
                .build();
        assertEquals(expected, actual);
    }

    @Test
    public void testXsiTypeSelectsSubtypeInsideVirtualWrapper() throws IOException, SAXException {
        String input = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "input/xsi-type-virtual.xml"), StandardCharsets.UTF_8);
        xsdValidator.validate(new StreamSource(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8))));

        // The VIRTUAL wrapper makes Jackson buffer the container's children before reading them, so the
        // `shape` elements are read from buffered tokens rather than straight from the XML.
        WrappedShapeContainer actual = xmlMapper.readValue(input, WrappedShapeContainer.class);

        WrappedShapeContainer expected = WrappedShapeContainer.builder()
                .setWrappedShapeContainerModel(WrappedShapeContainerModel.builder()
                        .addShape(Circle.builder().setColour("red").setRadius(new BigDecimal("2")))
                        .addShape(com.rosetta.extension.test.Square.builder().setColour("blue").setSide(new BigDecimal("3")))
                        .addShape(Shape.builder().setColour("green")))
                .build();
        assertEquals(expected, actual);
    }

    @Test
    public void testSubtypeIsWrittenWithXsiType() throws Exception {
        ShapeContainer container = ShapeContainer.builder()
                .addShape(Circle.builder().setColour("red").setRadius(new BigDecimal("2")))
                .addShape(com.rosetta.extension.test.Square.builder().setColour("blue").setSide(new BigDecimal("3")))
                .addShape(Shape.builder().setColour("green"))
                .build();

        String xml = xmlMapper.writeValueAsString(container);

        xsdValidator.validate(new StreamSource(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))));
        assertEquals(Arrays.asList("{urn:my.schema}Circle", "{urn:my.extension}Square", null), xsiTypesOfShapeElements(xml));
        assertEquals(container, xmlMapper.readValue(xml, ShapeContainer.class));
    }

    @Test
    public void testSubtypeInsideVirtualWrapperIsWrittenWithXsiType() throws Exception {
        WrappedShapeContainer container = WrappedShapeContainer.builder()
                .setWrappedShapeContainerModel(WrappedShapeContainerModel.builder()
                        .addShape(Circle.builder().setColour("red").setRadius(new BigDecimal("2")))
                        .addShape(com.rosetta.extension.test.Square.builder().setColour("blue").setSide(new BigDecimal("3")))
                        .addShape(Shape.builder().setColour("green")))
                .build();

        String xml = xmlMapper.writeValueAsString(container);

        xsdValidator.validate(new StreamSource(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))));
        assertEquals(Arrays.asList("{urn:my.schema}Circle", "{urn:my.extension}Square", null), xsiTypesOfShapeElements(xml));
        assertEquals(container, xmlMapper.readValue(xml, WrappedShapeContainer.class));
    }

    @Test
    public void testXsiTypeInNoNamespaceUnderADefaultNamespaceFailsToWrite() throws Exception {
        // Unprefixed, `Circle` would read back as {urn:my.schema}Circle under the root's xmlns="urn:my.schema".
        ObjectMapper mapper = mapperWithXsdTypeNames(Collections.singletonMap("com.rosetta.test.Circle", "Circle"));
        ShapeContainer container = ShapeContainer.builder()
                .addShape(Circle.builder().setColour("red").setRadius(new BigDecimal("2")))
                .build();

        IOException e = assertThrows(IOException.class, () -> mapper.writeValueAsString(container));

        assertTrue(e.getMessage().contains("no namespace") && e.getMessage().contains("urn:my.schema"), e.getMessage());
    }

    @Test
    public void testXsiTypeIsNotReadAsAFieldWhenNoTypeHasAnXsdTypeName() throws Exception {
        ObjectMapper mapper = RosettaObjectMapperCreator.forXML(new RosettaXMLConfiguration(Collections.emptyMap())).create();

        String tree = mapper.readTree("<a xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xsi:type=\"Foo\"><b>1</b></a>").toString();

        assertEquals("{\"type\":\"Foo\",\"b\":\"1\"}", tree);
    }

    @Test
    public void testXsiTypeIsNotAnUnknownPropertyOfATypeWithoutSubtypes() throws Exception {
        // AnimalContainer has no subtype with an XSD type name, but other types in the configuration do.
        String xml = "<AnimalContainer xmlns=\"urn:my.schema\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" "
                + "xsi:type=\"AnimalContainer\"></AnimalContainer>";

        AnimalContainer actual = xmlMapper.readerFor(AnimalContainer.class)
                .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .readValue(xml);

        assertEquals(AnimalContainer.builder().build(), actual);
    }

    @Test
    public void testXsiTypeDeclaresItsNamespacesWhenNoEnclosingElementDoes() throws Exception {
        // Without the root's configured xmlns and xmlns:xsi attributes, the writer has to declare both
        // namespaces the xsi:type attribute needs on the element itself.
        RosettaXMLConfiguration config;
        try (InputStream inputStream = configUrl.openStream()) {
            config = RosettaXMLConfiguration.load(inputStream);
        }
        Map<ModelSymbolId, TypeXMLConfiguration> typeConfigs = new HashMap<>(config.getTypeConfigMap());
        typeConfigs.remove(ModelSymbolId.fromQualifiedName("com.rosetta.test.ShapeContainer"));
        ObjectMapper mapper = RosettaObjectMapperCreator.forXML(new RosettaXMLConfiguration(typeConfigs)).create();
        ShapeContainer container = ShapeContainer.builder()
                .addShape(Circle.builder().setColour("red").setRadius(new BigDecimal("2")))
                .addShape(com.rosetta.extension.test.Square.builder().setColour("blue").setSide(new BigDecimal("3")))
                .build();

        String xml = mapper.writeValueAsString(container);

        assertEquals(Arrays.asList("{urn:my.schema}Circle", "{urn:my.extension}Square"), xsiTypesOfShapeElements(xml));
        assertEquals(container, mapper.readValue(xml, ShapeContainer.class));
    }

    /** The xsi:type of each {@code shape} element, resolved to {@code {namespace}localName}, or null where it has none. */
    private static List<String> xsiTypesOfShapeElements(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        org.w3c.dom.Document document = factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
        NodeList shapes = document.getElementsByTagNameNS("*", "shape");
        List<String> result = new ArrayList<>();
        for (int i = 0; i < shapes.getLength(); i++) {
            Element shape = (Element) shapes.item(i);
            if (!shape.hasAttributeNS(XMLConstants.W3C_XML_SCHEMA_INSTANCE_NS_URI, "type")) {
                result.add(null);
                continue;
            }
            String value = shape.getAttributeNS(XMLConstants.W3C_XML_SCHEMA_INSTANCE_NS_URI, "type");
            int colon = value.indexOf(':');
            String prefix = colon < 0 ? null : value.substring(0, colon);
            result.add("{" + shape.lookupNamespaceURI(prefix) + "}" + value.substring(colon + 1));
        }
        return result;
    }

    @Test
    public void testXsiTypeNamingAnUnconfiguredTypeReadsTheDeclaredType() throws IOException {
        String input = "<ShapeContainer xmlns=\"urn:my.schema\" xmlns:ext=\"urn:my.extension\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">"
                + "<shape xsi:type=\"ext:Triangle\"><colour>red</colour></shape>"
                + "</ShapeContainer>";

        ShapeContainer actual = xmlMapper.readValue(input, ShapeContainer.class);

        ShapeContainer expected = ShapeContainer.builder()
                .addShape(Shape.builder().setColour("red"))
                .build();
        assertEquals(expected, actual);
    }

    @Test
    public void testSubtypeWithoutXsdTypeIsWrittenAsItsNearestConfiguredSupertype() throws Exception {
        // RuneOnlyCircle has no XSD type of its own; Circle is the nearest supertype that has one.
        ShapeContainer container = ShapeContainer.builder()
                .addShape(RuneOnlyCircle.builder().setColour("red").setRadius(new BigDecimal("2")))
                .build();

        String xml = xmlMapper.writeValueAsString(container);

        xsdValidator.validate(new StreamSource(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))));
        assertEquals(Arrays.asList("{urn:my.schema}Circle"), xsiTypesOfShapeElements(xml));
        assertEquals(ShapeContainer.builder().addShape(Circle.builder().setColour("red").setRadius(new BigDecimal("2"))).build(),
                xmlMapper.readValue(xml, ShapeContainer.class));
    }

    @Test
    public void testXsiTypeThatIsNotAQNameReadsTheDeclaredType() throws IOException {
        // Neither value is a QName an XML document can write: `{abc` does not even parse as one, and
        // `{urn:my.schema}Circle` must not be taken as the Circle type.
        String input = "<ShapeContainer xmlns=\"urn:my.schema\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">"
                + "<shape xsi:type=\"{abc\"><colour>red</colour></shape>"
                + "<shape xsi:type=\"{urn:my.schema}Circle\"><colour>blue</colour></shape>"
                + "</ShapeContainer>";

        ShapeContainer actual = xmlMapper.readValue(input, ShapeContainer.class);

        assertEquals(ShapeContainer.builder()
                .addShape(Shape.builder().setColour("red"))
                .addShape(Shape.builder().setColour("blue"))
                .build(), actual);
    }

    @Test
    public void testXsiTypeStillReachesAPropertyNamedType() throws IOException {
        // The configuration names XSD types, but TypeWithTypeElement has no configured subtypes, so its
        // xsi:type attribute reaches its property named `type` as the document wrote it.
        TypeWithTypeElement actual = xmlMapper.readValue("<TypeWithTypeElement xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" "
                + "xmlns:p=\"urn:p\" xsi:type=\"p:Foo\"><firstElement>first</firstElement></TypeWithTypeElement>", TypeWithTypeElement.class);

        assertEquals(TypeWithTypeElement.builder().setFirstElement("first").setType("p:Foo").build(), actual);
    }

    @Test
    public void testXsiTypeInANamespaceContainingABrace() throws IOException {
        ObjectMapper mapper = mapperWithXsdTypeNames(Collections.singletonMap("com.rosetta.test.Circle", "urn:a}b/Circle"));

        ShapeContainer actual = mapper.readValue("<ShapeContainer xmlns=\"urn:my.schema\" xmlns:p=\"urn:a}b\" "
                + "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">"
                + "<shape xsi:type=\"p:Circle\"><colour>red</colour><radius>2</radius></shape></ShapeContainer>", ShapeContainer.class);

        assertEquals(Circle.class, actual.getShape().get(0).getType());
    }

    @Test
    public void testXsiTypeSelectsATypeWhoseEntryIsMarkedAbstract() throws IOException {
        // `abstract` belongs to an element of the same name, as when the importer merges an abstract element
        // into its type's entry; it does not stop xsi:type selecting the type.
        RosettaXMLConfiguration config;
        try (InputStream inputStream = configUrl.openStream()) {
            config = RosettaXMLConfiguration.load(inputStream);
        }
        Map<ModelSymbolId, TypeXMLConfiguration> typeConfigs = new HashMap<>(config.getTypeConfigMap());
        typeConfigs.put(ModelSymbolId.fromQualifiedName("com.rosetta.test.Circle"), new TypeXMLConfiguration(
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(true), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.of("urn:my.schema/Circle")));
        ObjectMapper mapper = RosettaObjectMapperCreator.forXML(new RosettaXMLConfiguration(typeConfigs)).create();

        ShapeContainer actual = mapper.readValue("<ShapeContainer xmlns=\"urn:my.schema\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">"
                + "<shape xsi:type=\"Circle\"><colour>red</colour><radius>2</radius></shape></ShapeContainer>", ShapeContainer.class);

        assertEquals(Circle.class, actual.getShape().get(0).getType());
    }

    @Test
    public void testXsiTypeNamingANoNamespaceType() throws IOException {
        ObjectMapper mapper = mapperWithXsdTypeNames(Collections.singletonMap("com.rosetta.test.Circle", "Circle"));

        // No default namespace, so the unprefixed xsi:type names a type in no namespace.
        ShapeContainer actual = mapper.readValue("<ShapeContainer xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">"
                + "<shape xsi:type=\"Circle\"><colour>red</colour><radius>2</radius></shape></ShapeContainer>", ShapeContainer.class);

        assertEquals(Circle.class, actual.getShape().get(0).getType());
    }

    @Test
    public void testXsiTypeThatIsNotAValidQNameReadsTheDeclaredType() throws IOException {
        String input = "<ShapeContainer xmlns=\"urn:my.schema\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">"
                + "<shape xsi:type=\":Circle\"><colour>red</colour></shape>"
                + "<shape xsi:type=\"Circle:\"><colour>blue</colour></shape>"
                + "</ShapeContainer>";

        ShapeContainer actual = xmlMapper.readValue(input, ShapeContainer.class);

        assertEquals(ShapeContainer.builder()
                .addShape(Shape.builder().setColour("red"))
                .addShape(Shape.builder().setColour("blue"))
                .build(), actual);
    }

    @Test
    public void testXsiTypeWarningEscapesControlCharacters() throws IOException {
        Logger logger = (Logger) LoggerFactory.getLogger(
                "com.regnosys.rosetta.common.serialisation.xml.deserialization.XsiTypeDeserializer");
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            xmlMapper.readValue("<ShapeContainer xmlns=\"urn:my.schema\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">"
                    + "<shape xsi:type=\"un:Tri&#10;angle\"><colour>red</colour></shape></ShapeContainer>", ShapeContainer.class);
        } finally {
            logger.detachAppender(appender);
        }

        assertEquals(1, appender.list.size());
        String message = appender.list.get(0).getFormattedMessage();
        assertTrue(message.contains("un:Tri\\u000aangle"), message);
    }

    @Test
    public void testSubtypeTwoLevelsBelowAConfiguredTypeIsWrittenAsThatType() throws Exception {
        ShapeContainer container = ShapeContainer.builder()
                .addShape(RuneOnlyCircleChild.builder().setColour("red").setRadius(new BigDecimal("2")))
                .build();

        String xml = xmlMapper.writeValueAsString(container);

        assertEquals(Arrays.asList("{urn:my.schema}Circle"), xsiTypesOfShapeElements(xml));
    }

    @Test
    public void testSubtypeWithNoConfiguredTypeBelowTheDeclaredOneIsWrittenWithoutXsiType() throws Exception {
        ShapeContainer container = ShapeContainer.builder()
                .addShape(RuneOnlyShape.builder().setColour("red"))
                .build();

        String xml = xmlMapper.writeValueAsString(container);

        xsdValidator.validate(new StreamSource(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))));
        assertEquals(Collections.singletonList(null), xsiTypesOfShapeElements(xml));
    }

    /** The test mapper, with the XSD type names of the given Rune types replaced. */
    private ObjectMapper mapperWithXsdTypeNames(Map<String, String> xsdTypeNames) throws IOException {
        RosettaXMLConfiguration config;
        try (InputStream inputStream = configUrl.openStream()) {
            config = RosettaXMLConfiguration.load(inputStream);
        }
        Map<ModelSymbolId, TypeXMLConfiguration> typeConfigs = new HashMap<>(config.getTypeConfigMap());
        xsdTypeNames.forEach((type, xsdTypeName) -> {
            ModelSymbolId id = ModelSymbolId.fromQualifiedName(type);
            TypeXMLConfiguration c = typeConfigs.get(id);
            typeConfigs.put(id, new TypeXMLConfiguration(c.getSubstitutionFor(), c.getSubstitutionGroup(), c.getXmlElementName(),
                    c.getXmlElementFullyQualifiedName(), c.getAbstract(), c.getXmlAttributes(), c.getAttributes(),
                    c.getEnumValues(), c.getContentModel(), Optional.of(xsdTypeName)));
        });
        return RosettaObjectMapperCreator.forXML(new RosettaXMLConfiguration(typeConfigs)).create();
    }

    @Test
    public void testRootOfTypeWithConfiguredSubtypesIsRead() throws IOException {
        // `Shape` has configured subtypes, so the root element is read through the xsi:type check too.
        Shape plain = xmlMapper.readValue("<shape xmlns=\"urn:my.schema\"><colour>red</colour></shape>", Shape.class);
        Shape circle = xmlMapper.readValue("<shape xmlns=\"urn:my.schema\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xsi:type=\"Circle\">"
                + "<colour>red</colour><radius>2</radius></shape>", Shape.class);

        assertEquals(Shape.builder().setColour("red").build(), plain);
        assertEquals(Circle.builder().setColour("red").setRadius(new BigDecimal("2")).build(), circle);
    }

    @Test
    public void testXsiTypeWarningNamesTheRootElement() throws IOException {
        Logger logger = (Logger) LoggerFactory.getLogger(
                "com.regnosys.rosetta.common.serialisation.xml.deserialization.XsiTypeDeserializer");
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            xmlMapper.readValue("<shape xmlns=\"urn:my.schema\" xmlns:ext=\"urn:my.extension\" "
                    + "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xsi:type=\"ext:Triangle\">"
                    + "<colour>red</colour></shape>", Shape.class);
        } finally {
            logger.detachAppender(appender);
        }

        assertEquals(1, appender.list.size());
        assertTrue(appender.list.get(0).getFormattedMessage().startsWith("Reading <shape> as com.rosetta.test.Shape"),
                appender.list.get(0).getFormattedMessage());
    }

    @Test
    public void testSubtypeSelectedByXsiTypeIsReadInPlace() throws IOException, SAXException {
        // The base-namespace <llama> is told apart from the extension one only by its namespace, which is
        // lost once an element's tokens are buffered (see testBaseNamespaceSubstitutionDeserialisation).
        // Reading the <shape> that xsi:type selects without buffering it keeps that namespace.
        String input = "<ShapeContainer xmlns=\"urn:my.schema\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">"
                + "<shape xsi:type=\"Pen\"><colour>green</colour><llama name=\"Fluffy\"><fluffiness>3</fluffiness></llama></shape>"
                + "</ShapeContainer>";
        xsdValidator.validate(new StreamSource(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8))));

        ShapeContainer actual = xmlMapper.readValue(input, ShapeContainer.class);

        ShapeContainer expected = ShapeContainer.builder()
                .addShape(Pen.builder().setColour("green").setAnimal(Llama.builder().setName("Fluffy").setFluffiness(3)))
                .build();
        assertEquals(expected, actual);
    }

    @Test
    public void testElementWithoutAttributesIsNotReadAsItsFirstChildsXsiType() throws IOException {
        // The first <shape> has no attributes, so the XML reader has already moved on to its first child
        // when the element is read. That child's xsi:type must not select the type of the <shape>.
        String input = "<ShapeContainer xmlns=\"urn:my.schema\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">"
                + "<shape><colour xsi:type=\"Circle\">red</colour></shape>"
                + "<shape xsi:type=\"Circle\"><colour>blue</colour><radius>2</radius></shape>"
                + "</ShapeContainer>";

        ShapeContainer actual = xmlMapper.readValue(input, ShapeContainer.class);

        assertEquals(Shape.class, actual.getShape().get(0).getType());
        assertEquals(Circle.builder().setColour("blue").setRadius(new BigDecimal("2")).build(), actual.getShape().get(1));
    }

    @Test
    public void testXsiTypeWithUndeclaredPrefixReadsTheDeclaredType() throws IOException {
        String input = "<ShapeContainer xmlns=\"urn:my.schema\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">"
                + "<shape xsi:type=\"undeclared:Square\"><colour>red</colour></shape>"
                + "</ShapeContainer>";

        ShapeContainer actual = xmlMapper.readValue(input, ShapeContainer.class);

        ShapeContainer expected = ShapeContainer.builder()
                .addShape(Shape.builder().setColour("red"))
                .build();
        assertEquals(expected, actual);
    }

    @Test
    public void testPolymorphicReplacementDeserialisationWithTokenBufferParser() throws IOException {
        String input = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "input/polymorphic-replacement-token-buffer-parser.xml"), StandardCharsets.UTF_8);

        // Test deserialisation
        WrappedAnimalContainer actual = xmlMapper.readValue(input, WrappedAnimalContainer.class);

        WrappedAnimalContainer expected = WrappedAnimalContainer.builder()
                .setWrappedAnimalContainerModel(WrappedAnimalContainerModel.builder()
                    .setAnimal(com.rosetta.extension.test.Snake.builder().setName("Snakee")
                            .setSnakeExtensionModel(SnakeExtensionModel.builder().setDeadliness("MostlyHarmless"))
                )).build();

        assertEquals(expected, actual);
    }

    @Test
    public void testPolymorphicReplacementDeserialisationAmbiguousChoice() throws IOException {
        String input = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "input/polymorphic-replacement-ambiguous-choice.xml"), StandardCharsets.UTF_8);

        // Test deserialisation
        WrappedAnimalContainer actual = xmlMapper.readValue(input, WrappedAnimalContainer.class);

        WrappedAnimalContainer expected = WrappedAnimalContainer.builder()
                .setWrappedAnimalContainerModel(WrappedAnimalContainerModel.builder()
                        .setAnimal(com.rosetta.extension.test.Camel.builder().setName("Humpee")
                                .setHumps(2))
                ).build();

        assertEquals(expected, actual);
    }

    @Test
    public void testBaseNamespaceSubstitutionDeserialisation() throws IOException {
        // The input document is valid against schema.xsd: the unprefixed <llama> element
        // inherits the default namespace urn:my.schema, so per XML namespace semantics it
        // can only be the base com.rosetta.test.Llama (urn:my.schema/llama), never the
        // extension one — even though its content is also acceptable to the extension
        // type's content model.
        String input = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "input/base-namespace-substitution.xml"), StandardCharsets.UTF_8);

        AnimalContainer actual = xmlMapper.readValue(input, AnimalContainer.class);

        AnimalContainer expected = AnimalContainer.builder()
                .setAnimal(Llama.builder().setName("Fluffy").setFluffiness(3))
                .build();

        assertEquals(expected, actual);
    }

    @Test
    @Disabled //TODO: decide on the best approach to fixing this, details referenced in https://github.com/finos/rune-common/issues/662
    public void testBaseNamespaceSubstitutionDeserialisationWithTokenBufferParser() throws IOException {
        // Same schema-valid document as testBaseNamespaceSubstitutionDeserialisation, but
        // the substituted attribute sits inside a VIRTUAL wrapper. The unwrapped property
        // is buffered through a TokenBuffer, which discards XML namespace information, so
        // SubstitutedMethodProperty cannot do the namespace lookup and instead guesses
        // between all types registered under the local name "llama", keeping whichever
        // populates the most fields. The identical content fills more fields on the
        // extension Llama (its VIRTUAL llamaDetailsModel wrapper object is counted too),
        // so this currently resolves to com.rosetta.extension.test.Llama even though the
        // element's namespace unambiguously identifies the base Llama (urn:my.schema/llama).
        String input = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "input/base-namespace-substitution-token-buffer-parser.xml"), StandardCharsets.UTF_8);

        WrappedAnimalContainer actual = xmlMapper.readValue(input, WrappedAnimalContainer.class);

        WrappedAnimalContainer expected = WrappedAnimalContainer.builder()
                .setWrappedAnimalContainerModel(WrappedAnimalContainerModel.builder()
                        .setAnimal(Llama.builder().setName("Fluffy").setFluffiness(3)))
                .build();

        assertEquals(expected, actual);
    }

    @Test
    // TODO: test non-substituted groups should not perform substitution
    public void testSubstitutionGroupSerialisation() throws IOException {
        AnimalContainer animalContainer = AnimalContainer.builder()
                .setAnimal(Goat.builder().setName("Goatee").build())
                .build();

        String licenseHeader = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/license-header.xml"), StandardCharsets.UTF_8);
        // Test serialisation
        String actualXML = licenseHeader + xmlMapper
                .writerWithDefaultPrettyPrinter()
                .writeValueAsString(animalContainer);
        String expectedXML = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/substitution-group.xml"), StandardCharsets.UTF_8);
        assertEquals(expectedXML, actualXML);

        // Test deserialisation
        AnimalContainer actual = xmlMapper.readValue(expectedXML, AnimalContainer.class);
        assertEquals(animalContainer, actual);
    }

    @Test
    public void testMultiCardinalitySubstitutionGroupSerialisation() throws IOException {
        Zoo zoo = Zoo.builder()
                .addAnimal(Goat.builder().setName("Goatee").build())
                .addAnimal(Cow.builder().setName("Moomoo").build())
                .addAnimal(Shark.builder().setName("Jaws").build())
                .addAnimal(Salmon.builder().setName("Sashimi").build())
                .build();

        String licenseHeader = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/license-header.xml"), StandardCharsets.UTF_8);
        // Test serialisation
        String actualXML = licenseHeader + xmlMapper
                .writerWithDefaultPrettyPrinter()
                .writeValueAsString(zoo);
        String expectedXML = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/substitution-group-multi.xml"), StandardCharsets.UTF_8);
        assertEquals(expectedXML, actualXML);

        // Test deserialisation
        Zoo actual = xmlMapper.readValue(expectedXML, Zoo.class);
        assertEquals(zoo, actual);
    }

    @Test
    public void testMulticardinalityAttributeInsideVirtualAttribute() throws IOException {
        Party party = Party.builder()
                .setPartyNameModel(PartyNameModel.builder()
                        .setPartyName("my name"))
                .setPartyModel(PartyModel.builder()
                        .addPartyId("myId1")
                        .addPartyId("myId2"))
                .build();

        String licenseHeader = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/license-header.xml"), StandardCharsets.UTF_8);
        // Test serialisation
        String actualXML = licenseHeader + xmlMapper
                .writerWithDefaultPrettyPrinter()
                .writeValueAsString(party);
        String expectedXML = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/virtual-attributes.xml"), StandardCharsets.UTF_8);
        assertEquals(expectedXML, actualXML);

        // Test deserialisation
        Party actual = xmlMapper.readValue(expectedXML, Party.class);
        assertEquals(party, actual);
    }

    @Test
    public void testSubstitutionGroupLegacyV2Serialisation() throws IOException {
        AnimalContainer animalContainer = AnimalContainer.builder()
                .setAnimal(Goat.builder().setName("Goatee").build())
                .build();

        ObjectMapper legacyObjectMapper = getLegacyV2ObjectMapper();

        String licenseHeader = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/license-header.xml"), StandardCharsets.UTF_8);
        // Test serialisation
        String actualXML = licenseHeader + legacyObjectMapper
                .writerWithDefaultPrettyPrinter()
                .writeValueAsString(animalContainer);
        String expectedXML = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/substitution-group.xml"), StandardCharsets.UTF_8);
        assertEquals(expectedXML, actualXML);

        // Test deserialisation
        AnimalContainer actual = legacyObjectMapper.readValue(expectedXML, AnimalContainer.class);
        assertEquals(animalContainer, actual);
    }

    @Test
    public void testMultiCardinalitySubstitutionGroupLegacyV2Serialisation() throws IOException {
        Zoo zoo = Zoo.builder()
                .addAnimal(Goat.builder().setName("Goatee").build())
                .addAnimal(Cow.builder().setName("Moomoo").build())
                .build();

        ObjectMapper legacyObjectMapper = getLegacyV2ObjectMapper();

        String licenseHeader = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/license-header.xml"), StandardCharsets.UTF_8);
        // Test serialisation
        String actualXML = licenseHeader + legacyObjectMapper
                .writerWithDefaultPrettyPrinter()
                .writeValueAsString(zoo);
        String expectedXML = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/substitution-group-multi-legacy.xml"), StandardCharsets.UTF_8);
        assertEquals(expectedXML, actualXML);

        // Test deserialisation
        Zoo actual = legacyObjectMapper.readValue(expectedXML, Zoo.class);
        assertEquals(zoo, actual);
    }

    @Test
    public void testSubstitutionGroupLegacyV1Serialisation() throws IOException {
        AnimalContainer animalContainer = AnimalContainer.builder()
                .setAnimal(Goat.builder().setName("Goatee").build())
                .build();

        ObjectMapper legacyObjectMapper = getLegacyV1ObjectMapper();

        String licenseHeader = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/license-header.xml"), StandardCharsets.UTF_8);
        // Test serialisation
        String actualXML = licenseHeader + legacyObjectMapper
                .writerWithDefaultPrettyPrinter()
                .writeValueAsString(animalContainer);
        String expectedXML = Resources.toString(Resources.getResource(XML_TEST_RESOURCES + "expected/substitution-group.xml"), StandardCharsets.UTF_8);
        assertEquals(expectedXML, actualXML);

        // Test deserialisation
        AnimalContainer actual = legacyObjectMapper.readValue(expectedXML, AnimalContainer.class);
        assertEquals(animalContainer, actual);
    }

    private ObjectMapper getLegacyV1ObjectMapper() {
        return RosettaObjectMapperCreator.forXML(getLegacyV1RosettaXMLConfiguration()).create();
    }

    private RosettaXMLConfiguration getLegacyV1RosettaXMLConfiguration() {
        try (InputStream inputStream = configUrl.openStream()) {
            final RosettaXMLConfiguration config = RosettaXMLConfiguration.load(inputStream);
            Map<ModelSymbolId, TypeXMLConfiguration> newTypeConfigMap = new HashMap<>();

            config.getTypeConfigMap().forEach((modelSymbolId, typeXMLConfiguration) -> {
                if (!typeXMLConfiguration.getAbstract().orElse(false)) {
                    Optional<Map<String, AttributeXMLConfiguration>> newAttributeXmlConfiguration = typeXMLConfiguration.getAttributes()
                            .map(attributes -> {
                                Map<String, AttributeXMLConfiguration> newAttributes = new HashMap<>();
                                attributes.forEach((key, attr) -> {
                                    AttributeXMLConfiguration newAttributeConfiguration = new AttributeXMLConfiguration(attr.getXmlName(),
                                            attr.getXmlAttributes(),
                                            attr.getXmlRepresentation(),
                                            attr.getElementRef(), //populate substitution group with what is now elementRef as per legacy format
                                            Optional.empty());
                                    newAttributes.put(key, newAttributeConfiguration);
                                });
                                return newAttributes;
                            });

                    TypeXMLConfiguration newTypeXmlConfiguration = new TypeXMLConfiguration(
                            deriveLegacyV1SubstitutionFor(modelSymbolId, typeXMLConfiguration), //populate with type to substitute for as in v1 format
                            Optional.empty(), //empty substitution group as in v1 format
                            typeXMLConfiguration.getXmlElementName(),
                            Optional.empty(), //blank out XmlElementFullyQualifiedName as per legacy format
                            Optional.empty(), //blank out abstract as per legacy format
                            typeXMLConfiguration.getXmlAttributes(),
                            newAttributeXmlConfiguration,
                            typeXMLConfiguration.getEnumValues(),
                            Optional.empty()
                    );
                    newTypeConfigMap.put(modelSymbolId, newTypeXmlConfiguration);
                }
            });

            return new RosettaXMLConfiguration(newTypeConfigMap);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private Optional<ModelSymbolId> deriveLegacyV1SubstitutionFor(ModelSymbolId modelSymbolId, TypeXMLConfiguration typeXMLConfiguration) {
        return typeXMLConfiguration.getSubstitutionGroup()
                .map(substitutionGroup -> {
                    String name = substitutionGroup.replaceAll(".*/(.*?)$", "$1");
                    name = name.substring(0, 1).toUpperCase() + name.substring(1);
                    DottedPath namespace = modelSymbolId.getNamespace();
                    return new ModelSymbolId(namespace, name);
                });
    }


    private ObjectMapper getLegacyV2ObjectMapper() {
        return RosettaObjectMapperCreator.forXML(getLegacyV2RosettaXMLConfiguration()).create();
    }

    private RosettaXMLConfiguration getLegacyV2RosettaXMLConfiguration() {
        try (InputStream inputStream = configUrl.openStream()) {
            final RosettaXMLConfiguration config = RosettaXMLConfiguration.load(inputStream);
            Map<ModelSymbolId, TypeXMLConfiguration> newTypeConfigMap = new HashMap<>();

            config.getTypeConfigMap().forEach((modelSymbolId, typeXMLConfiguration) -> {
                if (!typeXMLConfiguration.getAbstract().orElse(false)) {
                    Optional<Map<String, AttributeXMLConfiguration>> newAttributeXmlConfiguration = typeXMLConfiguration.getAttributes()
                            .map(attributes -> {
                                Map<String, AttributeXMLConfiguration> newAttributes = new HashMap<>();
                                attributes.forEach((key, attr) -> {
                                    AttributeXMLConfiguration newAttributeConfiguration = new AttributeXMLConfiguration(attr.getXmlName(),
                                            attr.getXmlAttributes(),
                                            attr.getXmlRepresentation(),
                                            attr.getElementRef(), //populate substitution group with what is now elementRef as per legacy format
                                            Optional.empty());
                                    newAttributes.put(key, newAttributeConfiguration);
                                });
                                return newAttributes;
                            });

                    TypeXMLConfiguration newTypeXmlConfiguration = new TypeXMLConfiguration(
                            typeXMLConfiguration.getSubstitutionFor(),
                            typeXMLConfiguration.getSubstitutionGroup(),
                            typeXMLConfiguration.getXmlElementName(),
                            Optional.empty(), //blank out XmlElementFullyQualifiedName as per legacy format
                            Optional.empty(), //blank out abstract as per legacy format
                            typeXMLConfiguration.getXmlAttributes(),
                            newAttributeXmlConfiguration,
                            typeXMLConfiguration.getEnumValues(),
                            Optional.empty()
                    );
                    newTypeConfigMap.put(modelSymbolId, newTypeXmlConfiguration);
                }
            });

            return new RosettaXMLConfiguration(newTypeConfigMap);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
