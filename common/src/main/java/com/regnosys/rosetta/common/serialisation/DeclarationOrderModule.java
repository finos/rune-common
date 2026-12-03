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

import com.fasterxml.jackson.databind.AnnotationIntrospector;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.introspect.BeanPropertyDefinition;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.BeanPropertyWriter;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;
import com.rosetta.model.lib.RosettaModelObject;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Writes a Rune type's JSON properties in the order the type declares its attributes, inherited attributes first.
 * Without it, Jackson orders a property whose generated field name differs from the property ({@code iDN} for
 * {@code IDN}) by reflection on the getters, which is unspecified and changes between runs.
 *
 * <p>Properties named in an explicit {@code @JsonPropertyOrder} stay first, as Jackson placed them, and the rest
 * follow in declaration order. The properties are left as Jackson ordered them when the mapper or the class sorts
 * alphabetically, for classes that are not Rune types, and for a Rune type whose {@code process} does not visit every
 * property under its JSON name, such as the hand-written {@code MetaFields}, or whose empty instance cannot be built
 * or visited.</p>
 */
class DeclarationOrderModule extends SimpleModule {

    private static final long serialVersionUID = 1L;

    DeclarationOrderModule() {
        super(DeclarationOrderModule.class.getSimpleName());
        setSerializerModifier(new DeclarationOrderSorter());
    }

    private static final class DeclarationOrderSorter extends BeanSerializerModifier {

        private static final long serialVersionUID = 1L;

        @Override
        public List<BeanPropertyWriter> orderProperties(SerializationConfig config, BeanDescription beanDesc,
                List<BeanPropertyWriter> beanProperties) {
            AnnotationIntrospector introspector = config.getAnnotationIntrospector();
            Boolean classSortsAlphabetically = introspector.findSerializationSortAlphabetically(beanDesc.getClassInfo());
            if (classSortsAlphabetically != null ? classSortsAlphabetically
                    : config.isEnabled(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)) {
                return beanProperties;
            }
            Map<String, Integer> positions = readDeclarationPositions(beanDesc.getBeanClass());
            Set<String> explicitlyOrdered = explicitlyOrderedNames(introspector.findSerializationPropertyOrder(beanDesc.getClassInfo()), beanDesc);
            List<BeanPropertyWriter> ordered = new ArrayList<>();
            List<BeanPropertyWriter> rest = new ArrayList<>();
            for (BeanPropertyWriter property : beanProperties) {
                if (explicitlyOrdered.contains(property.getName())) {
                    ordered.add(property);
                } else if (positions.containsKey(property.getName())) {
                    rest.add(property);
                } else {
                    return beanProperties;
                }
            }
            rest.sort(Comparator.comparingInt(property -> positions.get(property.getName())));
            ordered.addAll(rest);
            return ordered;
        }
    }

    /** The JSON names of the properties {@code explicitOrder} names, by JSON or internal name, as Jackson matches them. */
    private static Set<String> explicitlyOrderedNames(String[] explicitOrder, BeanDescription beanDesc) {
        Set<String> names = new HashSet<>();
        if (explicitOrder == null) {
            return names;
        }
        names.addAll(Arrays.asList(explicitOrder));
        for (BeanPropertyDefinition property : beanDesc.findProperties()) {
            if (names.contains(property.getInternalName())) {
                names.add(property.getName());
            }
        }
        return names;
    }

    /** Each attribute name of the Rune type {@code beanClass} is or implements, by declaration position; empty for other classes. */
    private static Map<String, Integer> readDeclarationPositions(Class<?> beanClass) {
        Map<String, Integer> positions = new HashMap<>();
        Method builder = RosettaModelObject.class.isAssignableFrom(beanClass) ? findBuilderFactory(beanClass) : null;
        if (builder == null) {
            return positions;
        }
        List<String> attributeNames;
        try {
            attributeNames = DeclarationOrderReader.readAttributeNames((RosettaModelObject) builder.invoke(null));
        } catch (IllegalAccessException | InvocationTargetException | RuntimeException e) {
            // a type whose empty instance cannot be built or visited, such as one nested in a non-public class,
            // keeps Jackson's order rather than failing to serialise
            return positions;
        }
        for (String name : attributeNames) {
            positions.putIfAbsent(name, positions.size());
        }
        return positions;
    }

    /** The static {@code builder()} of the generated Rune type interface: {@code beanClass} itself, or the interface enclosing its implementation or builder. */
    private static Method findBuilderFactory(Class<?> beanClass) {
        for (Class<?> candidate = beanClass; candidate != null; candidate = candidate.getEnclosingClass()) {
            try {
                Method builder = candidate.getMethod("builder");
                if (Modifier.isStatic(builder.getModifiers()) && candidate.isAssignableFrom(beanClass)
                        && RosettaModelObject.class.isAssignableFrom(builder.getReturnType())) {
                    return builder;
                }
            } catch (NoSuchMethodException e) {
                // not the generated type interface: try the enclosing class
            }
        }
        return null;
    }
}
