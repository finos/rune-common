package com.regnosys.rosetta.common.serialisation.fix.processor;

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

import com.rosetta.model.lib.records.Date;
import quickfix.CharField;
import quickfix.DataDictionary;
import quickfix.FieldMap;
import quickfix.FieldType;
import quickfix.UtcTimestampPrecision;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

public final class FIXSerializerFormatter {

    // FIX LocalMktDate, UTCDateOnly and MonthYear (day form) are all written as YYYYMMDD.
    private static final DateTimeFormatter FIX_DATE = DateTimeFormatter.ofPattern("uuuuMMdd");

    private static final Set<FieldType> DATE_TYPES = EnumSet.of(
            FieldType.LOCALMKTDATE, FieldType.UTCDATEONLY, FieldType.UTCDATE, FieldType.MONTHYEAR);
    private static final Set<FieldType> TIMESTAMP_TYPES = EnumSet.of(FieldType.UTCTIMESTAMP, FieldType.TIME);
    private static final Set<FieldType> TIME_ONLY_TYPES = EnumSet.of(FieldType.UTCTIMEONLY);

    private FIXSerializerFormatter() {
    }

    public static void setField(FieldMap target, DataDictionary dictionary, int tag, Object value) {
        if (value == null) {
            return;
        }

        if (value instanceof String) {
            target.setString(tag, (String) value);
            return;
        }

        FieldType fieldType = dictionary.getFieldType(tag);

        if (value instanceof Boolean) {
            setBoolean(target, tag, fieldType, (Boolean) value);
        } else if (value instanceof BigDecimal) {
            setDecimal(target, tag, fieldType, (BigDecimal) value);
        } else if (value instanceof Character) {
            requireType(tag, fieldType, FieldType.CHAR);
            target.setField(new CharField(tag, (Character) value));
        } else if (value instanceof Date) {
            setDate(target, tag, fieldType, value, ((Date) value).toLocalDate());
        } else if (value instanceof LocalDate) {
            setDate(target, tag, fieldType, value, (LocalDate) value);
        } else if (value instanceof ZonedDateTime) {
            // FIX timestamps are UTC: convert, keeping the instant.
            LocalDateTime utc = ((ZonedDateTime) value).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
            setTimestamp(target, tag, fieldType, value, utc);
        } else if (value instanceof LocalDateTime) {
            // A Rune dateTime has no zone, so it is written as given and taken to be UTC.
            setTimestamp(target, tag, fieldType, value, (LocalDateTime) value);
        } else if (value instanceof LocalTime) {
            setTimeOnly(target, tag, fieldType, value, (LocalTime) value);
        } else {
            target.setString(tag, value.toString());
        }
    }

    private static void setBoolean(FieldMap target, int tag, FieldType fieldType, Boolean value) {
        requireType(tag, fieldType, FieldType.BOOLEAN);
        target.setBoolean(tag, value);
    }

    private static void setDecimal(FieldMap target, int tag, FieldType fieldType, BigDecimal value) {

        switch (fieldType) {
            case INT:
            case NUMINGROUP:
            case SEQNUM:
            case LENGTH:
                try {
                    target.setInt(tag, value.intValueExact());
                } catch (ArithmeticException e) {
                    throw new IllegalArgumentException(String.format("Invalid value '%s' for FIX field %s of type %s", value, tag, fieldType), e);
                }
                break;

            case PRICE:
            case AMT:
            case QTY:
            case FLOAT:
            case PRICEOFFSET:
            case PERCENTAGE:
                target.setDecimal(tag, value);
                break;

            default:
                target.setString(tag, value.toPlainString());
                break;
        }
    }

    private static void setDate(FieldMap target, int tag, FieldType fieldType, Object source, LocalDate value) {
        if (DATE_TYPES.contains(fieldType)) {
            target.setString(tag, value.format(FIX_DATE));
        } else {
            setUnformattedTemporal(target, tag, fieldType, source, DATE_TYPES);
        }
    }

    private static void setTimestamp(FieldMap target, int tag, FieldType fieldType, Object source, LocalDateTime utc) {
        if (TIMESTAMP_TYPES.contains(fieldType)) {
            target.setUtcTimeStamp(tag, utc, precisionFor(utc.getNano()));
        } else {
            setUnformattedTemporal(target, tag, fieldType, source, TIMESTAMP_TYPES);
        }
    }

    private static void setTimeOnly(FieldMap target, int tag, FieldType fieldType, Object source, LocalTime value) {
        if (TIME_ONLY_TYPES.contains(fieldType)) {
            target.setUtcTimeOnly(tag, value, precisionFor(value.getNano()));
        } else {
            setUnformattedTemporal(target, tag, fieldType, source, TIME_ONLY_TYPES);
        }
    }

    /**
     * A date or time going to a FIX date/time field of another kind (for example a date to a UTCTimestamp field)
     * cannot be written correctly, so it is rejected. Any other field type keeps the value's own string form.
     */
    private static void setUnformattedTemporal(FieldMap target, int tag, FieldType fieldType, Object source, Set<FieldType> expected) {
        if (DATE_TYPES.contains(fieldType) || TIMESTAMP_TYPES.contains(fieldType) || TIME_ONLY_TYPES.contains(fieldType)) {
            requireType(tag, fieldType, expected.toArray(new FieldType[0]));
        }
        target.setString(tag, source.toString());
    }

    // Uses the shortest of millis, micros or nanos that keeps every digit of the value's fraction of a second.
    private static UtcTimestampPrecision precisionFor(int nanos) {
        if (nanos % 1_000_000 == 0) {
            return UtcTimestampPrecision.MILLIS;
        }
        if (nanos % 1_000 == 0) {
            return UtcTimestampPrecision.MICROS;
        }
        return UtcTimestampPrecision.NANOS;
    }

    // Validates source values against their FIX dictionary field types.
    private static void requireType(int tag, FieldType actual, FieldType... expected) {
        for (FieldType expectedType : expected) {
            if (actual == expectedType) {
                return;
            }
        }
        throw new IllegalArgumentException(String.format("FIX field %s has type %s; expected one of %s", tag, actual, Arrays.toString(expected)));
    }
}
