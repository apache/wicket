/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.wicket.csp;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CSPDirectiveTest {

    @Test
    void scriptSrcAttrAndStyleSrcAttributesSupportValuesFromSpec()
    {
        CSPDirective.SCRIPT_SRC_ATTR.checkValueForDirective(CSPDirectiveSrcValue.NONE, List.of());
        CSPDirective.SCRIPT_SRC_ATTR.checkValueForDirective(CSPDirectiveSrcValue.UNSAFE_INLINE, List.of());
        CSPDirective.SCRIPT_SRC_ATTR.checkValueForDirective(CSPDirectiveSrcValue.UNSAFE_HASHES, List.of());
        CSPDirective.SCRIPT_SRC_ATTR.checkValueForDirective(CSPDirectiveSrcValue.REPORT_SAMPLE, List.of());

        CSPDirective.STYLE_SRC_ATTR.checkValueForDirective(CSPDirectiveSrcValue.NONE, List.of());
        CSPDirective.STYLE_SRC_ATTR.checkValueForDirective(CSPDirectiveSrcValue.UNSAFE_INLINE, List.of());
        CSPDirective.STYLE_SRC_ATTR.checkValueForDirective(CSPDirectiveSrcValue.UNSAFE_HASHES, List.of());
        CSPDirective.STYLE_SRC_ATTR.checkValueForDirective(CSPDirectiveSrcValue.REPORT_SAMPLE, List.of());
    }

    @Test
    void scriptSrcAttrAndStyleSrcAttributesDoesNotSupportOthersAndNone()
    {
        assertThrows(IllegalArgumentException.class, () ->
                CSPDirective.SCRIPT_SRC_ATTR.checkValueForDirective(CSPDirectiveSrcValue.NONE, List.of(CSPDirectiveSrcValue.UNSAFE_INLINE)));

        assertThrows(IllegalArgumentException.class, () ->
                CSPDirective.STYLE_SRC_ATTR.checkValueForDirective(CSPDirectiveSrcValue.NONE, List.of(CSPDirectiveSrcValue.UNSAFE_HASHES)));
    }

    @Test
    void scriptSrcAttrAndStyleSrcAttributesDoesNotSupportNoneAndOthers()
    {
        assertThrows(IllegalArgumentException.class, () ->
                CSPDirective.SCRIPT_SRC_ATTR.checkValueForDirective(CSPDirectiveSrcValue.UNSAFE_INLINE, List.of(CSPDirectiveSrcValue.NONE)));

        assertThrows(IllegalArgumentException.class, () ->
                CSPDirective.STYLE_SRC_ATTR.checkValueForDirective(CSPDirectiveSrcValue.UNSAFE_HASHES, List.of(CSPDirectiveSrcValue.NONE)));
    }

    @Test
    void requireTrustedTypesForSupportsScriptOnly()
    {
        CSPDirective.REQUIRE_TRUSTED_TYPES_FOR.checkValueForDirective(new FixedCSPValue("'script'"), List.of());

        assertThrows(IllegalArgumentException.class, () ->
                CSPDirective.REQUIRE_TRUSTED_TYPES_FOR.checkValueForDirective(new FixedCSPValue("script"), List.of()));

        assertThrows(IllegalArgumentException.class, () ->
                CSPDirective.REQUIRE_TRUSTED_TYPES_FOR.checkValueForDirective(new FixedCSPValue("'style'"), List.of()));

        assertThrows(IllegalArgumentException.class, () ->
                CSPDirective.REQUIRE_TRUSTED_TYPES_FOR.checkValueForDirective(CSPDirectiveSrcValue.SELF, List.of()));

        assertThrows(IllegalArgumentException.class, () ->
                CSPDirective.REQUIRE_TRUSTED_TYPES_FOR.checkValueForDirective(new FixedCSPValue("'script'"), List.of(new FixedCSPValue("'script'"))));
    }

    @Test
    void trustedTypesSupportsValuesFromSpec()
    {
        CSPDirective.TRUSTED_TYPES.checkValueForDirective(new FixedCSPValue("wicket"), List.of());
        CSPDirective.TRUSTED_TYPES.checkValueForDirective(new FixedCSPValue("my-Policy_1#=/@.%"), List.of(new FixedCSPValue("wicket")));
        CSPDirective.TRUSTED_TYPES.checkValueForDirective(new FixedCSPValue("'allow-duplicates'"), List.of(new FixedCSPValue("wicket")));
        CSPDirective.TRUSTED_TYPES.checkValueForDirective(new FixedCSPValue("*"), List.of(new FixedCSPValue("'allow-duplicates'")));
        CSPDirective.TRUSTED_TYPES.checkValueForDirective(new FixedCSPValue("'none'"), List.of());
    }

    @Test
    void trustedTypesDoesNotSupportOtherValues()
    {
        assertThrows(IllegalArgumentException.class, () ->
                CSPDirective.TRUSTED_TYPES.checkValueForDirective(new FixedCSPValue("'wicket'"), List.of()));

        assertThrows(IllegalArgumentException.class, () ->
                CSPDirective.TRUSTED_TYPES.checkValueForDirective(new FixedCSPValue("wicket default"), List.of()));

        assertThrows(IllegalArgumentException.class, () ->
                CSPDirective.TRUSTED_TYPES.checkValueForDirective(new FixedCSPValue("wicket;"), List.of()));

        assertThrows(IllegalArgumentException.class, () ->
                CSPDirective.TRUSTED_TYPES.checkValueForDirective(new FixedCSPValue("'self'"), List.of()));

        assertThrows(IllegalArgumentException.class, () ->
                CSPDirective.TRUSTED_TYPES.checkValueForDirective(CSPDirectiveSrcValue.SELF, List.of()));

        assertThrows(IllegalArgumentException.class, () ->
                CSPDirective.TRUSTED_TYPES.checkValueForDirective(CSPDirectiveSrcValue.WILDCARD, List.of()));
    }

    @Test
    void trustedTypesSupportsNoneOfCSPDirectiveSrcValue()
    {
        CSPDirective.TRUSTED_TYPES.checkValueForDirective(CSPDirectiveSrcValue.NONE, List.of());

        CSPHeaderConfiguration configuration = new CSPHeaderConfiguration()
                .add(CSPDirective.TRUSTED_TYPES, CSPDirectiveSrcValue.NONE);

        assertEquals("trusted-types 'none'", configuration.renderHeaderValue(null, null));
    }

    @Test
    void trustedTypesDoesNotSupportNoneAndOthers()
    {
        assertThrows(IllegalArgumentException.class, () ->
                CSPDirective.TRUSTED_TYPES.checkValueForDirective(new FixedCSPValue("'none'"), List.of(new FixedCSPValue("wicket"))));

        assertThrows(IllegalArgumentException.class, () ->
                CSPDirective.TRUSTED_TYPES.checkValueForDirective(new FixedCSPValue("wicket"), List.of(new FixedCSPValue("'none'"))));

        assertThrows(IllegalArgumentException.class, () ->
                CSPDirective.TRUSTED_TYPES.checkValueForDirective(CSPDirectiveSrcValue.NONE, List.of(new FixedCSPValue("wicket"))));

        assertThrows(IllegalArgumentException.class, () ->
                CSPDirective.TRUSTED_TYPES.checkValueForDirective(new FixedCSPValue("wicket"), List.of(CSPDirectiveSrcValue.NONE)));

        assertThrows(IllegalArgumentException.class, () ->
                CSPDirective.TRUSTED_TYPES.checkValueForDirective(CSPDirectiveSrcValue.NONE, List.of(CSPDirectiveSrcValue.NONE)));
    }

    @Test
    void requireTrustedTypesIsIdempotent()
    {
        CSPHeaderConfiguration configuration = new CSPHeaderConfiguration().requireTrustedTypes()
                .requireTrustedTypes();

        assertEquals("require-trusted-types-for 'script'; trusted-types wicket",
                configuration.renderHeaderValue(null, null));
    }

    @Test
    void trustedTypesAreRenderedInHeader()
    {
        CSPHeaderConfiguration configuration = new CSPHeaderConfiguration().requireTrustedTypes()
                .add(CSPDirective.TRUSTED_TYPES, "myPolicy", "'allow-duplicates'");

        assertEquals("require-trusted-types-for 'script'; trusted-types wicket myPolicy 'allow-duplicates'",
                configuration.renderHeaderValue(null, null));
    }

    @ParameterizedTest
    @ValueSource(strings = { "cspviolation", "/csp-report" })
    void reportUriAcceptsRelativePath(String path)
    {
        CSPHeaderConfiguration configuration = new CSPHeaderConfiguration().reportBackAt(path);

        assertEquals(path,
                configuration.getDirectives().get(CSPDirective.REPORT_URI).get(0).toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://evil.example/report",
            "http://report.example.com",
            "//evil.example/report",
            "///evil.example/report",
            "https:evil.example/r",
            "javascript:alert(1)",
            "data:text/plain,x",
            "csp violation",
            "cspviolation;script-src",
            "cspviolation,default-src",
            "cspviolation/\u00e9"
    })
    void reportUriRejectsInvalidOrNonRelativePath(String path)
    {
        assertThrows(IllegalArgumentException.class,
                () -> new CSPHeaderConfiguration().reportBackAt(path));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://cdn.example/a;script-src",
            "https://cdn.example/a,default-src",
            "https://cdn.example/\u00e9",
            "https://cdn.example/a\u007f",
            "*.example.com;object-src",
            "*.example.com,default-src"
    })
    void srcDirectiveRejectsCspDelimitersAndNonAscii(String value)
    {
        assertThrows(IllegalArgumentException.class,
                () -> new CSPHeaderConfiguration().add(CSPDirective.IMG_SRC, value));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://cdn.example:8443/path?a=1&b=2",
            "*.example.com",
            "data:",
            "'sha256-47DEQpj8HBSa+/TImW+5JCeuQeRkm5NMpJWZG3hSuFU='"
    })
    void srcDirectiveAcceptsValidCspValues(String value)
    {
        CSPHeaderConfiguration configuration = new CSPHeaderConfiguration()
                .add(CSPDirective.IMG_SRC, value);

        assertEquals("img-src " + value, configuration.renderHeaderValue(null, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://collector.example/report;script-src",
            "https://collector.example/report,default-src",
            "https://collector.example/report/\u00e9",
            "https://collector.example/report\u007f"
    })
    void reportUriDirectiveRejectsCspDelimitersAndNonAscii(String uri)
    {
        assertThrows(IllegalArgumentException.class,
                () -> new CSPHeaderConfiguration().add(CSPDirective.REPORT_URI, uri));
    }

    @Test
    void strictHasTheEmbeddingProtection()
    {
        CSPHeaderConfiguration strict = new CSPHeaderConfiguration().strict();
        CSPHeaderConfiguration unsafeInline = new CSPHeaderConfiguration().unsafeInline();

        assertEquals(List.of(CSPDirectiveSrcValue.SELF),
                strict.getDirectives().get(CSPDirective.FRAME_ANCESTORS));
        assertEquals(List.of(CSPDirectiveSrcValue.NONE),
                strict.getDirectives().get(CSPDirective.OBJECT_SRC));
        assertFalse(unsafeInline.getDirectives().containsKey(CSPDirective.FRAME_ANCESTORS));
        assertFalse(unsafeInline.getDirectives().containsKey(CSPDirective.OBJECT_SRC));
    }

    @Test
    void strictAllowsOnlyScriptsWithTheNonce()
    {
        CSPHeaderConfiguration strict = new CSPHeaderConfiguration().strict();

        assertEquals(List.of(CSPDirectiveSrcValue.NONCE),
                strict.getDirectives().get(CSPDirective.SCRIPT_SRC));
    }

    @Test
    void strictDynamicCanBeAddedToTheScriptsOfStrict()
    {
        CSPHeaderConfiguration strict = new CSPHeaderConfiguration().strict()
                .add(CSPDirective.SCRIPT_SRC, CSPDirectiveSrcValue.STRICT_DYNAMIC);

        assertEquals(List.of(CSPDirectiveSrcValue.NONCE, CSPDirectiveSrcValue.STRICT_DYNAMIC),
                strict.getDirectives().get(CSPDirective.SCRIPT_SRC));
    }

    @Test
    void strictSubmitsFormsToTheCurrentHostOnly()
    {
        CSPHeaderConfiguration strict = new CSPHeaderConfiguration().strict();
        CSPHeaderConfiguration unsafeInline = new CSPHeaderConfiguration().unsafeInline();

        assertEquals(List.of(CSPDirectiveSrcValue.SELF),
                strict.getDirectives().get(CSPDirective.FORM_ACTION));
        assertFalse(unsafeInline.getDirectives().containsKey(CSPDirective.FORM_ACTION));
    }

    @Test
    void anotherHostCanBeAddedToTheOnesThatFormsAreSubmittedTo()
    {
        CSPHeaderConfiguration strict = new CSPHeaderConfiguration().strict()
                .add(CSPDirective.FORM_ACTION, "https://login.example");

        assertEquals(List.of("'self'", "https://login.example"),
                strict.getDirectives()
                        .get(CSPDirective.FORM_ACTION)
                        .stream()
                        .map(value -> value.render(null, null))
                        .toList());
    }

    @Test
    void objectSrcOfStrictIsRemovedBeforeAValueIsAddedToIt()
    {
        assertThrows(IllegalArgumentException.class, () -> new CSPHeaderConfiguration().strict()
                .add(CSPDirective.OBJECT_SRC, CSPDirectiveSrcValue.SELF));

        CSPHeaderConfiguration strict = new CSPHeaderConfiguration().strict()
                .remove(CSPDirective.OBJECT_SRC)
                .add(CSPDirective.OBJECT_SRC, CSPDirectiveSrcValue.SELF);

        assertEquals(List.of(CSPDirectiveSrcValue.SELF),
                strict.getDirectives().get(CSPDirective.OBJECT_SRC));
    }

    @Test
    void anotherHostCanBeAddedToTheOnesThatEmbedAPage()
    {
        CSPHeaderConfiguration strict = new CSPHeaderConfiguration().strict()
                .add(CSPDirective.FRAME_ANCESTORS, "https://portal.example");

        assertEquals(List.of("'self'", "https://portal.example"),
                strict.getDirectives()
                        .get(CSPDirective.FRAME_ANCESTORS)
                        .stream()
                        .map(value -> value.render(null, null))
                        .toList());
    }

    @Test
    void aValueTheDirectiveAlreadyHoldsIsNotAddedAgain()
    {
        CSPHeaderConfiguration configuration = new CSPHeaderConfiguration()
                .add(CSPDirective.IMG_SRC, CSPDirectiveSrcValue.SELF)
                .add(CSPDirective.IMG_SRC, "https://images.example")
                .add(CSPDirective.IMG_SRC, CSPDirectiveSrcValue.SELF)
                .add(CSPDirective.IMG_SRC, "https://images.example")
                .add(CSPDirective.OBJECT_SRC, CSPDirectiveSrcValue.NONE)
                .add(CSPDirective.OBJECT_SRC, CSPDirectiveSrcValue.NONE);

        assertEquals("img-src 'self' https://images.example; object-src 'none'",
                configuration.renderHeaderValue(null, null));
    }

    @Test
    void noneStringIsRejectedNextToAnotherValue()
    {
        CSPHeaderConfiguration strict = new CSPHeaderConfiguration().strict();

        assertThrows(IllegalArgumentException.class,
                () -> strict.add(CSPDirective.FRAME_ANCESTORS, "'none'"));

        assertEquals(List.of(CSPDirectiveSrcValue.SELF),
                strict.getDirectives().get(CSPDirective.FRAME_ANCESTORS));
    }

    @Test
    void wildcardIsAcceptedNextToOtherValues()
    {
        CSPHeaderConfiguration configuration = new CSPHeaderConfiguration()
                .add(CSPDirective.IMG_SRC, CSPDirectiveSrcValue.WILDCARD)
                .add(CSPDirective.IMG_SRC, "data:")
                .add(CSPDirective.FONT_SRC, "data:", "*");

        assertEquals("img-src * data:; font-src data: *",
                configuration.renderHeaderValue(null, null));
    }

    @Test
    void embeddingProtectionIsNotAddedTwice()
    {
        CSPHeaderConfiguration configuration = new CSPHeaderConfiguration().strict()
                .enableStrictEmbeddingProtection()
                .enableStrictEmbeddingProtection();

        assertEquals(List.of(CSPDirectiveSrcValue.SELF),
                configuration.getDirectives().get(CSPDirective.FRAME_ANCESTORS));
        assertEquals(List.of(CSPDirectiveSrcValue.NONE),
                configuration.getDirectives().get(CSPDirective.OBJECT_SRC));
    }

    @Test
    void aSandboxWithoutValuesIsRenderedAsItsName()
    {
        CSPHeaderConfiguration configuration = new CSPHeaderConfiguration()
                .add(CSPDirective.DEFAULT_SRC, CSPDirectiveSrcValue.NONE)
                .sandbox()
                .add(CSPDirective.REPORT_URI, "https://reports.example/csp");

        assertEquals("default-src 'none'; sandbox; report-uri https://reports.example/csp",
                configuration.renderHeaderValue(null, null));
    }

    @Test
    void sandboxReplacesTheValues()
    {
        CSPHeaderConfiguration configuration = new CSPHeaderConfiguration()
                .sandbox(CSPDirectiveSandboxValue.ALLOW_SCRIPTS)
                .sandbox(CSPDirectiveSandboxValue.ALLOW_POPUPS,
                        CSPDirectiveSandboxValue.ALLOW_FORMS);

        assertEquals("sandbox allow-popups allow-forms",
                configuration.renderHeaderValue(null, null));
    }

    @Test
    void sandboxWithoutValuesAllowsNothingAgain()
    {
        CSPHeaderConfiguration configuration = new CSPHeaderConfiguration()
                .sandbox(CSPDirectiveSandboxValue.ALLOW_SCRIPTS)
                .sandbox();

        assertEquals("sandbox", configuration.renderHeaderValue(null, null));
    }

    @Test
    void presetsDoNotRequireTrustedTypes()
    {
        CSPHeaderConfiguration strict = new CSPHeaderConfiguration().strict();
        CSPHeaderConfiguration unsafeInline = new CSPHeaderConfiguration().unsafeInline();

        assertFalse(strict.getDirectives().containsKey(CSPDirective.REQUIRE_TRUSTED_TYPES_FOR));
        assertFalse(strict.getDirectives().containsKey(CSPDirective.TRUSTED_TYPES));
        assertFalse(unsafeInline.getDirectives().containsKey(CSPDirective.REQUIRE_TRUSTED_TYPES_FOR));
        assertFalse(unsafeInline.getDirectives().containsKey(CSPDirective.TRUSTED_TYPES));
    }
}
