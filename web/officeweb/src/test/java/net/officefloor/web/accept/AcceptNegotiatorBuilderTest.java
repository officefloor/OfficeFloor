/*-
 * #%L
 * Web Plug-in
 * %%
 * Copyright (C) 2005 - 2020 Daniel Sagenschneider
 * %%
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
 * #L%
 */

package net.officefloor.web.accept;

import java.util.LinkedList;
import java.util.List;
import java.util.function.Function;

import net.officefloor.frame.test.OfficeFrameTestCase;
import net.officefloor.server.http.HttpStatus;
import net.officefloor.server.http.HttpException;
import net.officefloor.server.http.HttpHeader;
import net.officefloor.server.http.mock.MockHttpRequestBuilder;
import net.officefloor.server.http.mock.MockHttpServer;
import net.officefloor.web.build.AcceptNegotiatorBuilder;
import net.officefloor.web.build.NoAcceptHandlersException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Tests the {@link AcceptNegotiatorBuilder} and it's built
 * {@link AcceptNegotiator}.
 *
 * @author Daniel Sagenschneider
 */
public class AcceptNegotiatorBuilderTest {

    /**
     * Ensure have at least one handler.
     */
    @Test
    public void noFactory() throws Exception {
        try {
            this.doTest(null, this.request(null, null));
            fail("Should not be successful");
        } catch (NoAcceptHandlersException ex) {
            assertEquals("Must have at least one AcceptHandler configured for the AcceptNegotiator",
                    ex.getMessage(), "Incorrect cause");
        }
    }

    /**
     * Ensure can negotiate based on input <code>content-type</code> as no
     * accept type.
     */
    @Test
    public void matchContentTypeAsNoAccept() throws Exception {
        this.doSpecificAndGenericTest("content/type", this.request(null, "content/type"), "application/not-match",
                "content/type");
    }

    /**
     * Ensure can negotiate based on input <code>content-type</code> as accept
     * any type.
     */
    @Test
    public void matchContentTypeAsWildcardAccept() throws Exception {
        this.doSpecificAndGenericTest("content/type", this.request("*/*", "content/type"), "application/not-match",
                "content/type");
    }

    /**
     * Default to first <code>content-type</code> if any.
     */
    @Test
    public void defaultFirstAsWildcardAccept() throws Exception {
        this.doTest("application/second", this.request("*/*"), "application/first", "application/second");
    }

    /**
     * Ensure 406 if no <code>content-type</code> acceptable.
     */
    @Test
    public void notMatchAccept() throws Exception {
        this.doSpecificAndGenericTest(null, this.request("not/match"), "application/json", "application/xml");
    }

    /**
     * Ensure matches on specific sub-type first.
     */
    @Test
    public void matchOnSubTypeFirst() throws Exception {
        this.doSpecificAndGenericTest("application/match", this.request("*/*,application/*,application/match"),
                "application/not-match", "application/match");
    }

    /**
     * Ensure matches on specific type first.
     */
    @Test
    public void matchOnTypeFirst() throws Exception {
        this.doSpecificAndGenericTest("application/match", this.request("*/*,application/*"), "not/match",
                "application/match");
    }

    /**
     * Ensure matches as per q priority.
     */
    @Test
    public void matchOnPriority() throws Throwable {
        this.doSpecificAndGenericTest("application/match",
                this.request("application/not-match;q=0.8,application/match;q=1"), "application/not-match",
                "application/match");
    }

    /**
     * Ensure matches as per q priority.
     */
    @Test
    public void matchOnPriorityBeforeWildcards() throws Throwable {
        this.doSpecificAndGenericTest("application/first",
                this.request("application/*,*/*,application/not-match;q=0.6,application/first;q=0.8"),
                "application/first", "application/not-match");
    }

    /**
     * Ensure ordering by most specific.
     */
    @Test
    public void matchKeepingOrderOfSameQValues() throws Exception {
        // Match becoming more specific
        List<String> availableContentTypes = new LinkedList<>();
        for (String availableContentType : new String[]{"wildcard/wildcard", "specific/wildcard", "specific/type",
                "parameter/type", "multiple/parameters"}) {
            availableContentTypes.add(availableContentType);

            this.doSpecificAndGenericTest(availableContentType,
                    this.request(
                            "*/*,specific/*,specific/type,parameter/type;one=parameter,multiple/parameters;has=two;parameters"),
                    availableContentTypes.toArray(new String[0]));
        }
    }

    /**
     * Ensure an accept type without <code>q</code> is of the highest priority.
     */
    @Test
    public void noQIsHighestPriority() throws Exception {
        this.doSpecificAndGenericTest("application/match",
                this.request("application/match,application/not-match;q=0.9"), "application/not-match",
                "application/match");
        this.doSpecificAndGenericTest("application/match",
                this.request("application/not-match;q=0.9,application/match"), "application/not-match",
                "application/match");
    }

    /**
     * Ensure the <code>q</code> of the most specific accept type applies (not
     * that of a wildcard also matching).
     */
    @Test
    public void mostSpecificQApplies() throws Exception {
        this.doTest("text/second", this.request("text/first;q=0.1,text/*"), "text/first", "text/second");
        this.doTest("text/second", this.request("text/*;q=0.1,text/second;q=0.5,*/*;q=0.2"), "text/first",
                "text/second", "other/type");
        this.doTest("other/type", this.request("text/*;q=0.1,*/*;q=0.2"), "text/first", "other/type");
    }

    /**
     * Ensure <code>q</code> of zero is not acceptable.
     */
    @Test
    public void zeroQNotAcceptable() throws Exception {
        this.doSpecificAndGenericTest(null, this.request("application/match;q=0"), "application/match");
        this.doTest("text/second", this.request("text/first;q=0,*/*"), "text/first", "text/second");
        this.doTest(null, this.request("text/first;q=0.0,text/*"), "text/first");
    }

    /**
     * Ensure <code>q</code> is compared by its value.
     */
    @Test
    public void qComparedByValue() throws Exception {
        this.doSpecificAndGenericTest("application/match",
                this.request("application/not-match;q=0.9,application/match;q=1.0"), "application/not-match",
                "application/match");
        this.doSpecificAndGenericTest("application/match",
                this.request("application/match;q=1,application/not-match;q=1.000"), "application/not-match",
                "application/match");
        this.doSpecificAndGenericTest("application/match",
                this.request("application/not-match;q=.5,application/match;q=0.75"), "application/not-match",
                "application/match");
    }

    /**
     * Ensure invalid <code>q</code> is rejected.
     */
    @Test
    public void invalidQ() throws Exception {
        for (String q : new String[]{"abc", "2", "1.5", "-1", "0.1234", "1.001", "0.5x", "."}) {
            try {
                this.doTest(null, this.request("application/match;q=" + q + ";other=param"), "application/match");
                fail("Should not be successful: " + q);
            } catch (HttpException ex) {
                assertEquals(HttpStatus.BAD_REQUEST, ex.getHttpStatus(), "Incorrect status for " + q);
            }
        }
    }

    /**
     * Ensure the last accept type is used when followed by a comma.
     */
    @Test
    public void trailingComma() throws Exception {
        this.doSpecificAndGenericTest("application/match", this.request("application/match,"),
                "application/not-match", "application/match");
        this.doSpecificAndGenericTest("application/match", this.request("application/match;q=0.5, "),
                "application/not-match", "application/match");
    }

    /**
     * Ensure can parse out values with spacing.
     */
    @Test
    public void parsingWithSpacing() throws Exception {
        this.doSpecificAndGenericTest("application/match",
                this.request(
                        "\t application/* \t ; \t q=0.5 \t , \t */* \t ; q=0.4 , application/match \t ; \t q=0.6 ; \t another = value \t ; param"),
                "application/not-match", "application/match");
    }

    /**
     * Ensure default matcher is used last.
     */
    @Test
    public void defaultContentTypeMatchedLast() throws Exception {
        String[] contentTypes = new String[]{"*/*", "type/*", "type/subtype"};
        this.doTest("type/subtype", this.request("type/subtype"), contentTypes);
        this.doTest("type/*", this.request("type/not"), contentTypes);
        this.doTest("*/*", this.request("not/not"), contentTypes);
    }

    @Test
    public void sameContentTypes() throws Exception {
        final String MULTIPLE_CONTENT_TYPE = "type/multiple";
        String[] handlers = this.doTest(MULTIPLE_CONTENT_TYPE, this.request(MULTIPLE_CONTENT_TYPE), MULTIPLE_CONTENT_TYPE, MULTIPLE_CONTENT_TYPE);
        assertEquals(2, handlers.length, "Incorrect number of handlers matched");
        for (int i = 0; i < handlers.length; i++) {
            assertEquals(MULTIPLE_CONTENT_TYPE, handlers[i], "Incorrect handler " + i);
        }
    }

    /**
     * Creates the {@link MockHttpRequestBuilder}.
     *
     * @param acceptHeaderValue <code>Accept</code> {@link HttpHeader} value.
     * @return {@link MockHttpRequestBuilder}.
     */
    private MockHttpRequestBuilder request(String acceptHeaderValue) {
        return this.request(acceptHeaderValue, null);
    }

    /**
     * Create the {@link MockHttpRequestBuilder}.
     *
     * @param acceptHeaderValue      <code>Accept</code> {@link HttpHeader} value.
     * @param contentTypeHeaderValue <code>Content-Type</code> {@link HttpHeader} value.
     * @return {@link MockHttpRequestBuilder}.
     */
    private MockHttpRequestBuilder request(String acceptHeaderValue, String contentTypeHeaderValue) {
        MockHttpRequestBuilder request = MockHttpServer.mockRequest();
        if (acceptHeaderValue != null) {
            request.header("accept", acceptHeaderValue);
        }
        if (contentTypeHeaderValue != null) {
            request.header("content-type", contentTypeHeaderValue);
        }
        return request;
    }

    /**
     * Undertakes the test and the generic test.
     *
     * @param expectedResult Expected result (<code>Content-Type</code> used as handler).
     * @param request        {@link MockHttpRequestBuilder}.
     * @param contentTypes   <code>Content-Type</code> instances to create handlers.
     */
    private void doSpecificAndGenericTest(String expectedResult, MockHttpRequestBuilder request, String... contentTypes)
            throws NoAcceptHandlersException {

        // Specific type test
        this.doTest(expectedResult, request, contentTypes);

        // Transform type to generic
        Function<String, String> transform = (type) -> type.split("/")[0] + "/*";

        // Setup for generic test
        if (expectedResult != null) {
            // Expected result, so transform only the result
            String genericType = transform.apply(expectedResult);
            for (int i = 0; i < contentTypes.length; i++) {
                if (expectedResult.equals(contentTypes[i])) {
                    contentTypes[i] = genericType;
                }
            }
            expectedResult = genericType;

        } else {
            // No expected, result so transform all types
            for (int i = 0; i < contentTypes.length; i++) {
                contentTypes[i] = transform.apply(contentTypes[i]);
            }
        }

        // Undertake generic type test
        this.doTest(expectedResult, request, contentTypes);
    }

    /**
     * Undertakes the test.
     *
     * @param expectedResult Expected result (<code>Content-Type</code> used as handler).
     * @param request        {@link MockHttpRequestBuilder}.
     * @param contentTypes   <code>Content-Type</code> instances to create handlers.
     * @return handlers.
     */
    private String[] doTest(String expectedResult, MockHttpRequestBuilder request, String... contentTypes)
            throws NoAcceptHandlersException {
        AcceptNegotiatorBuilder<String> builder = new AcceptNegotiatorBuilderImpl<>(String.class);
        for (String contentType : contentTypes) {
            builder.addHandler(contentType, contentType);
        }
        AcceptNegotiator<String> negotiator = builder.build();
        String[] results = negotiator.getHandler(request.build());
        assertEquals(expectedResult, results != null ? results[0] : null, "Incorrect result");
        return results;
    }

}
