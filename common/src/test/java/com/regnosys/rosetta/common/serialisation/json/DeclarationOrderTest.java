package com.regnosys.rosetta.common.serialisation.json;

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

import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.regnosys.rosetta.common.serialisation.RosettaObjectMapper;
import com.regnosys.rosetta.common.serialisation.RosettaObjectMapperCreator;
import com.regnosys.rosetta.common.serialisation.mixin.RosettaJSONModule;
import com.rosetta.model.metafields.MetaFields;
import org.junit.jupiter.api.Test;
import serialisation.test.declarationorder.Child;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DeclarationOrderTest {

    private static final String CHILD_JSON = "{\"AARDVARK\": 1, \"ALPHA\": \"a\", \"BETA\": {\"ALPHA\": \"a\", \"ZETA\": \"z\"},"
            + " \"MID\": [\"m\"], \"SCHEMED\": {\"value\": \"s\", \"meta\": {\"scheme\": \"x\"}}, \"ZETA\": \"z\"}";

    @Test
    void writesInheritedThenOwnAttributesInDeclarationOrder() throws Exception {
        JsonNode written = write(RosettaObjectMapper.getNewRosettaObjectMapper(), readChild());

        assertEquals(Arrays.asList("ZETA", "ALPHA", "MID", "SCHEMED", "BETA", "AARDVARK"), fieldNames(written));
        assertEquals(Arrays.asList("ZETA", "ALPHA"), fieldNames(written.get("BETA")));
    }

    @Test
    void writesABuilderInDeclarationOrder() throws Exception {
        JsonNode written = write(RosettaObjectMapper.getNewRosettaObjectMapper(), readChild().toBuilder());

        assertEquals(Arrays.asList("ZETA", "ALPHA", "MID", "SCHEMED", "BETA", "AARDVARK"), fieldNames(written));
    }

    @Test
    void mapperSortingAlphabeticallyStillSortsAlphabetically() throws Exception {
        ObjectMapper mapper = RosettaObjectMapper.getNewRosettaObjectMapper().configure(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY, true);

        assertEquals(Arrays.asList("AARDVARK", "ALPHA", "BETA", "MID", "SCHEMED", "ZETA"), fieldNames(write(mapper, readChild())));
    }

    @Test
    void explicitlyOrderedPropertiesComeFirstAndTheRestFollowInDeclarationOrder() throws Exception {
        ObjectMapper mapper = RosettaObjectMapper.getNewRosettaObjectMapper().addMixIn(Child.class, BetaThenAardvark.class);

        assertEquals(Arrays.asList("BETA", "AARDVARK", "ZETA", "ALPHA", "MID", "SCHEMED"), fieldNames(write(mapper, readChild())));
    }

    @JsonPropertyOrder({"BETA", "AARDVARK"})
    private interface BetaThenAardvark {
    }

    @Test
    void propertyExplicitlyOrderedByItsInternalNameStaysFirst() throws Exception {
        ObjectMapper mapper = RosettaObjectMapper.getNewRosettaObjectMapper().addMixIn(Child.class, AardvarkByInternalName.class);

        assertEquals(Arrays.asList("AARDVARK", "ZETA", "ALPHA", "MID", "SCHEMED", "BETA"), fieldNames(write(mapper, readChild())));
    }

    @JsonPropertyOrder({"aardvark"})
    private interface AardvarkByInternalName {
    }

    @Test
    void classSortingAlphabeticallyStillSortsAlphabetically() throws Exception {
        ObjectMapper mapper = RosettaObjectMapper.getNewRosettaObjectMapper().addMixIn(Child.class, Alphabetic.class);

        assertEquals(Arrays.asList("AARDVARK", "ALPHA", "BETA", "MID", "SCHEMED", "ZETA"), fieldNames(write(mapper, readChild())));
    }

    @JsonPropertyOrder(alphabetic = true)
    private interface Alphabetic {
    }

    @Test
    void keepsJacksonsOrderForAClassThatIsNotARuneType() throws Exception {
        assertEquals(withoutDeclarationOrder().writeValueAsString(new PlainBean()),
                RosettaObjectMapper.getNewRosettaObjectMapper().writeValueAsString(new PlainBean()));
    }

    public static class PlainBean {
        public String getZulu() {
            return "z";
        }

        public String getAlpha() {
            return "a";
        }
    }

    @Test
    void keepsJacksonsOrderForATypeWhoseProcessDoesNotVisitEveryProperty() throws Exception {
        // MetaFields.process visits "location" for the property JSON calls "scopedLocation", and never visits "address"
        MetaFields meta = MetaFields.builder().setScheme("s").setAddress("a").setScopedKey("k").setGlobalKey("g").build();
        assertEquals(withoutDeclarationOrder().writeValueAsString(meta), RosettaObjectMapper.getNewRosettaObjectMapper().writeValueAsString(meta));
    }

    private static ObjectMapper withoutDeclarationOrder() {
        return new RosettaObjectMapperCreator(new RosettaJSONModule(true), new ObjectMapper()).create();
    }

    private static Child readChild() throws Exception {
        return RosettaObjectMapper.getNewRosettaObjectMapper().readValue(CHILD_JSON, Child.class);
    }

    private static JsonNode write(ObjectMapper mapper, Object value) throws Exception {
        return new ObjectMapper().readTree(mapper.writeValueAsString(value));
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
