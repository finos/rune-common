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

import com.regnosys.rosetta.common.serialisation.RosettaObjectMapperCreator;
import com.regnosys.rosetta.common.serialisation.fix.processor.RuneFIXSerializerReport;
import com.rosetta.model.lib.records.Date;
import fix.test.trade.FixSide;
import fix.test.trade.FixSideEnum;
import fix.test.trade.FixTradeDatesReport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end tests that Rune date and time attributes are written in the FIX wire formats of their
 * dictionary field types, not as ISO-8601 (issue #815).
 *
 * <p>Uses {@code FixTradeDatesReport} from {@code rosetta/fix-trade-capture-report-type.rosetta} and
 * the test dictionary, where TradeDate is LOCALMKTDATE, TransactTime and TransBkdTime are
 * UTCTIMESTAMP, MDEntryDate is UTCDATEONLY, MDEntryTime is UTCTIMEONLY and MaturityMonthYear is
 * MONTHYEAR.
 */
class RuneFIXMapperDateTimeTest {

    private static final String CONFIG_PATH = "serialisation/fix/fix-test-config.json";

    private static RuneFIXMapper mapper;

    @BeforeAll
    static void loadMapper() throws IOException {
        try (InputStream config = RuneFIXMapperDateTimeTest.class.getClassLoader().getResourceAsStream(CONFIG_PATH)) {
            assertNotNull(config, CONFIG_PATH);
            mapper = (RuneFIXMapper) RosettaObjectMapperCreator.forFIX(config).create();
        }
    }

    @Test
    void shouldWriteDateAsYYYYMMDDForLocalMktDateField() {
        FixTradeDatesReport report = minimalReport().toBuilder()
                .setTradeDate(Date.of(2024, 1, 31))
                .build();

        assertEquals("75=20240131|571=TR-1|", body(mapper.writeValueAsString(report)));
    }

    @Test
    void shouldWriteDateAsYYYYMMDDForUtcDateOnlyField() {
        FixTradeDatesReport report = minimalReport().toBuilder()
                .setMdEntryDate(Date.of(2024, 1, 31))
                .build();

        assertEquals("272=20240131|571=TR-1|", body(mapper.writeValueAsString(report)));
    }

    @Test
    void shouldWriteDateAsYYYYMMDDForMonthYearField() {
        FixTradeDatesReport report = minimalReport().toBuilder()
                .setMaturityMonthYear(Date.of(2030, 6, 15))
                .build();

        assertEquals("200=20300615|571=TR-1|", body(mapper.writeValueAsString(report)));
    }

    @Test
    void shouldWriteZonedDateTimeAsUtcTimestampConvertedToUtc() {
        FixTradeDatesReport report = minimalReport().toBuilder()
                .setTransactTime(ZonedDateTime.of(2024, 1, 31, 10, 15, 30, 123_000_000, ZoneId.of("Europe/Paris")))
                .build();

        assertEquals("60=20240131-09:15:30.123|571=TR-1|", body(mapper.writeValueAsString(report)));
    }

    @Test
    void shouldWriteZonedDateTimeInUtcWithoutChangingTheInstant() {
        FixTradeDatesReport report = minimalReport().toBuilder()
                .setTransactTime(ZonedDateTime.of(2024, 12, 31, 23, 30, 0, 0, ZoneOffset.ofHours(-5)))
                .build();

        assertEquals("60=20250101-04:30:00.000|571=TR-1|", body(mapper.writeValueAsString(report)));
    }

    @Test
    void shouldWriteLocalDateTimeAsUtcTimestamp() {
        FixTradeDatesReport report = minimalReport().toBuilder()
                .setTransBkdTime(LocalDateTime.of(2024, 1, 31, 9, 15, 30, 5_000_000))
                .build();

        assertEquals("483=20240131-09:15:30.005|571=TR-1|", body(mapper.writeValueAsString(report)));
    }

    @Test
    void shouldKeepSubMillisecondPrecisionInUtcTimestamp() {
        FixTradeDatesReport report = minimalReport().toBuilder()
                .setTransBkdTime(LocalDateTime.of(2024, 1, 31, 9, 15, 30, 123_456_000))
                .build();

        assertEquals("483=20240131-09:15:30.123456|571=TR-1|", body(mapper.writeValueAsString(report)));
    }

    @Test
    void shouldWriteTimeAsUtcTimeOnly() {
        FixTradeDatesReport report = minimalReport().toBuilder()
                .setMdEntryTime(LocalTime.of(9, 15, 30))
                .build();

        assertEquals("273=09:15:30.000|571=TR-1|", body(mapper.writeValueAsString(report)));
    }

    @Test
    void shouldPassValidationWithEveryDateAndTimeFieldSet() {
        FixTradeDatesReport report = minimalReport().toBuilder()
                .setTradeDate(Date.of(2024, 1, 31))
                .setTransactTime(ZonedDateTime.of(2024, 1, 31, 10, 15, 30, 0, ZoneOffset.UTC))
                .setTransBkdTime(LocalDateTime.of(2024, 1, 31, 10, 15, 30))
                .setMdEntryDate(Date.of(2024, 1, 31))
                .setMdEntryTime(LocalTime.of(10, 15, 30))
                .setMaturityMonthYear(Date.of(2030, 6, 15))
                .addSide(FixSide.builder().setSide(FixSideEnum.BUY))
                .build();

        RuneFIXSerializerReport fixReport = mapper.writeValueAsFIXReport(report, true);

        assertTrue(fixReport.getIssues().isEmpty(), () -> fixReport.getIssues().stream()
                .map(issue -> issue.getCode() + ": " + issue.getMessage())
                .collect(Collectors.joining("; ")));
    }

    private static FixTradeDatesReport minimalReport() {
        return FixTradeDatesReport.builder()
                .setTradeReportID("TR-1")
                .build();
    }

    private static String body(String fix) {
        String readable = fix.replace('\u0001', '|');
        int start = readable.indexOf("|", readable.indexOf("35=")) + 1;
        int end = readable.lastIndexOf("10=");
        return readable.substring(start, end);
    }
}
