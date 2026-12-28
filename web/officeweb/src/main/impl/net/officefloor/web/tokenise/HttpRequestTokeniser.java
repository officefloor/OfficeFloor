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

package net.officefloor.web.tokenise;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import net.officefloor.server.http.HttpException;
import net.officefloor.server.http.HttpHeader;
import net.officefloor.server.http.HttpRequest;
import net.officefloor.server.http.ServerHttpConnection;
import net.officefloor.web.build.HttpArgumentParser;
import net.officefloor.web.build.HttpValueLocation;
import net.officefloor.web.escalation.BadRequestHttpException;
import net.officefloor.web.value.load.ValueLoader;

/**
 * Tokenises the {@link HttpRequest} for the path, parameters, fragment.
 *
 * @author Daniel Sagenschneider
 */
public class HttpRequestTokeniser {

    /**
     * {@link ThreadLocal} for the {@link ParseState}.
     */
    private static ThreadLocal<ParseState> parseState = new ThreadLocal<ParseState>() {
        @Override
        protected ParseState initialValue() {
            return new ParseState();
        }
    };

    /**
     * State of parsing.
     */
    private static class ParseState implements CharSequence {

        /**
         * Buffer with reasonable default size.
         */
        private char[] buffer = new char[256];

        /**
         * Bytes of consecutive <code>%HH</code> escapes (to decode together as UTF-8).
         */
        private byte[] escapedBytes = new byte[16];

        /**
         * Decoder of the escaped bytes, that reports bytes that are not UTF-8.
         */
        private final CharsetDecoder utf8Decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT);

        /**
         * Length of {@link CharSequence}.
         */
        private int length = 0;

        /*
         * ============= CharSequence ================
         */

        @Override
        public int length() {
            return this.length;
        }

        @Override
        public char charAt(int index) {
            return this.buffer[index];
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            throw new UnsupportedOperationException("Should not sub sequence " + this.getClass().getName());
        }

        @Override
        public String toString() {
            return new String(this.buffer, 0, this.length);
        }
    }

    /**
     * Tokenises the {@link HttpRequest} for the arguments to the
     * {@link ValueLoader}.
     *
     * @param request         {@link HttpRequest} to be tokenised.
     * @param valueLoader     {@link ValueLoader}.
     * @param argumentParsers {@link HttpArgumentParser} instances.
     * @throws HttpException If fails to tokenise the {@link HttpRequest}.
     */
    public static void tokeniseHttpRequest(HttpRequest request, HttpArgumentParser[] argumentParsers,
                                           ValueLoader valueLoader) throws HttpException {

        // Obtain the parse state (ready for use)
        ParseState state = parseState.get();

        // Load the query string arguments
        String requestUri = request.getUri();

        // Values to aid in parsing
        boolean isPathProcessed = false;
        int begin = 0; // start of contents
        int end = -1;
        String name = null;
        String value = null;
        boolean isRequireDecode = false;

        // Iterate over the contents, loading the parameters
        PARSING:
        for (int i = 0; i < requestUri.length(); i++) {
            char character = requestUri.charAt(i);

            // Handle based on character
            switch (character) {

                case '?':
                    // If not processing path then just include
                    if (!isPathProcessed) {
                        // No longer processing path
                        isPathProcessed = true;
                        begin = i + 1; // after '?'
                    }
                    break;

                case '=':
                    // Only the first '=' of a query parameter separates name from value
                    // (not within the path, and further '=' are part of the value)
                    if (isPathProcessed && (name == null)) {
                        // Flag to now obtain value
                        end = i; // before '='
                        name = decode(requestUri.substring(begin, end), isRequireDecode, state);
                        begin = i + 1; // after '='
                        end = -1;
                    }
                    break;

                case '+': // space
                case '%': // escaping
                    // Requires translating
                    isRequireDecode = true;
                    break;

                case '&':
                case ';':
                    // Not separating parameters within the path
                    if (!isPathProcessed) {
                        break;
                    }

                    // Have parameter name/value, so load
                    end = i; // before terminator
                    value = decode(requestUri.substring(begin, end), isRequireDecode, state);
                    if (name != null) {
                        valueLoader.loadValue(name, value, HttpValueLocation.QUERY);
                    } else if (value.length() > 0) {
                        // Parameter without value (empty parameter is nothing to load)
                        valueLoader.loadValue(value, "", HttpValueLocation.QUERY);
                    }
                    name = null;

                    // Reset for next parameter name/value
                    begin = i + 1; // after terminator
                    end = -1;
                    isRequireDecode = false;
                    break;

                case '#':
                    // Determine previous (path/parameter)
                    if (isPathProcessed) {
                        // At end of parameters as have fragment
                        end = i; // before '#'
                        break PARSING;
                    }
            }
        }

        // Determine if load final value
        if (isPathProcessed) {

            // Obtain the value
            if (end == -1) {
                end = requestUri.length();
            }
            value = decode(requestUri.substring(begin, end), isRequireDecode, state);

            // Load the value
            if (name != null) {
                valueLoader.loadValue(name, value, HttpValueLocation.QUERY);
            } else if (value.length() > 0) {
                // Parameter without value (empty parameter is nothing to load)
                valueLoader.loadValue(value, "", HttpValueLocation.QUERY);
            }
        }

        // Load the header arguments (and determine content type)
        String contentType = null;
        for (HttpHeader header : request.getHeaders()) {
            name = header.getName();
            value = header.getValue();

            // Load the header value
            valueLoader.loadValue(name, value, HttpValueLocation.HEADER);

            // Handle specific header values
            if ("content-type".equalsIgnoreCase(name)) {
                // Capture content type, for later parsing content
                contentType = header.getValue();
            }
        }

        // Load content arguments
        if ((contentType != null) && (argumentParsers != null)) {
            for (int i = 0; i < argumentParsers.length; i++) {
                HttpArgumentParser parser = argumentParsers[i];
                if (isMediaType(contentType, parser.getContentType())) {
                    parser.parse(request, valueLoader);
                    return; // use only first matching
                }
            }
        }
    }

    /**
     * Determines if the <code>content-type</code> value is of the media type. The
     * parameters (such as <code>charset</code>), surrounding spaces and case of
     * the <code>content-type</code> value are not part of its media type.
     *
     * @param contentType Value of the <code>content-type</code>.
     * @param mediaType   Media type.
     * @return <code>true</code> if the <code>content-type</code> is of the media type.
     */
    public static boolean isMediaType(String contentType, String mediaType) {
        if ((contentType == null) || (mediaType == null)) {
            return false;
        }
        int parameterIndex = contentType.indexOf(';');
        if (parameterIndex != -1) {
            contentType = contentType.substring(0, parameterIndex);
        }
        return contentType.trim().equalsIgnoreCase(mediaType.trim());
    }

    /**
     * Tokenises the <code>application/x-www-form-urlencoded</code> entity.
     *
     * @param request     {@link HttpRequest}.
     * @param valueLoader {@link ValueLoader}.
     * @throws HttpException If fails to tokenise the form content.
     */
    public static void tokeniseFormEntity(HttpRequest request, ValueLoader valueLoader) throws HttpException {

        // Obtain the parse state (ready for use)
        ParseState state = parseState.get();

        // Values to aid in parsing
        String name = null;
        String value = null;
        boolean isRequireDecode = false;

        // Parse the name / value pairs
        int index = 0;
        try {
            Reader reader = new InputStreamReader(request.getEntity().createBrowseInputStream(),
                    ServerHttpConnection.DEFAULT_HTTP_ENTITY_CHARSET);
            for (int character = reader.read(); character != -1; character = reader.read()) {

                // Load the value (ensuring enough space for value)
                if (index >= state.buffer.length) {
                    state.buffer = Arrays.copyOf(state.buffer, state.buffer.length * 2);
                }
                state.buffer[index] = (char) character;

                // Handle based on character
                switch (character) {

                    case '=':
                        // Only the first '=' of a parameter separates name from value
                        // (further '=' are part of the value)
                        if (name == null) {
                            // Flag to now obtain value
                            state.length = index; // before '='
                            name = decode(state, isRequireDecode, state);
                            index = -1; // reset to start
                        }
                        break;

                    case '+': // space
                    case '%': // escaping
                        // Requires translating
                        isRequireDecode = true;
                        break;

                    case '&':
                    case ';':
                        // Have parameter name/value, so load
                        state.length = index; // before terminator
                        value = decode(state, isRequireDecode, state);
                        if (name != null) {
                            valueLoader.loadValue(name, value, HttpValueLocation.ENTITY);
                        } else if (value.length() > 0) {
                            // Parameter without value (empty parameter is nothing to load)
                            valueLoader.loadValue(value, "", HttpValueLocation.ENTITY);
                        }
                        name = null;

                        // Reset for next parameter name/value
                        index = -1; // reset to start
                        isRequireDecode = false;
                        break;
                }

                // Increment for next index
                index++;
            }
        } catch (IOException ex) {
            throw new HttpException(ex);
        }

        // Load the final value
        state.length = index;
        value = decode(state, isRequireDecode, state);
        if (name != null) {
            valueLoader.loadValue(name, value, HttpValueLocation.ENTITY);
        } else if (value.length() > 0) {
            // Parameter without value (empty parameter is nothing to load)
            valueLoader.loadValue(value, "", HttpValueLocation.ENTITY);
        }
    }

    /**
     * Enum providing the escape state for translating.
     */
    private static enum EscapeState {
        NONE, HIGH, LOW
    }

    /**
     * Enables decoding the input value.
     *
     * @param value Value to be decoded.
     * @return Decoded value.
     */
    public static String decode(CharSequence value) {
        return decode(value, true, true, parseState.get());
    }

    /**
     * Enables decoding a value of the path. Within the path <code>+</code> is
     * itself (it is only a space within the query string and form).
     *
     * @param value Value of the path to be decoded.
     * @return Decoded value.
     */
    public static String decodePath(CharSequence value) {
        return decode(value, true, false, parseState.get());
    }

    /**
     * Decodes the text (with <code>+</code> being a space).
     *
     * @param text            Text to be decoded.
     * @param isRequireDecode Indicates if requires decoding.
     * @param state           {@link ParseState}.
     * @return Decoded text.
     * @throws HttpException If fails to translate.
     */
    private static String decode(CharSequence text, boolean isRequireDecode, ParseState state) throws HttpException {
        return decode(text, isRequireDecode, true, state);
    }

    /**
     * Decodes the text.
     *
     * @param text            Text to be decoded.
     * @param isRequireDecode Indicates if requires decoding.
     * @param isPlusSpace     Indicates if <code>+</code> is a space.
     * @param state           {@link ParseState}.
     * @return Decoded text.
     * @throws HttpException If fails to translate.
     */
    private static String decode(CharSequence text, boolean isRequireDecode, boolean isPlusSpace, ParseState state)
            throws HttpException {

        // Determine if require decode
        if (!isRequireDecode) {
            // No decode required
            return text.toString();
        }

        // Obtain the temporary buffer
        char[] buffer = state.buffer;

        // Ensure temporary buffer large enough
        if ((buffer == null) || (buffer.length < text.length())) {
            // Increase buffer size (translation should not be bigger)
            buffer = new char[text.length()];

            // Make available for further translations
            state.buffer = buffer;
        }

        // Ensure able to hold the escaped bytes (each takes three characters)
        if (state.escapedBytes.length < (text.length() / 3)) {
            state.escapedBytes = new byte[text.length() / 3];
        }
        byte[] escapedBytes = state.escapedBytes;
        int escapedCount = 0;

        // Iterate over parameter text translating
        int charIndex = 0;
        EscapeState escape = EscapeState.NONE;
        byte highBits = 0;
        for (int i = 0; i < text.length(); i++) {
            char character = text.charAt(i);

            // Handle on whether escaping
            switch (escape) {
                case NONE:
                    // Not escaped so handle character
                    if (character == '%') {
                        // Escaping
                        escape = EscapeState.HIGH;
                        break;
                    }

                    // End of consecutive escapes, so decode them
                    if (escapedCount > 0) {
                        charIndex = decodeEscapedBytes(escapedBytes, escapedCount, buffer, charIndex, text, state);
                        escapedCount = 0;
                    }

                    // Load the character (translating to space if required)
                    buffer[charIndex++] = ((character == '+') && isPlusSpace) ? ' ' : character;
                    break;

                case HIGH:
                    // Obtain the high bits for escaping
                    highBits = decodeEscapedCharToBits(character);
                    escape = EscapeState.LOW;
                    break;

                case LOW:
                    // Have low bits, so obtain escaped byte
                    byte lowBits = decodeEscapedCharToBits(character);
                    escapedBytes[escapedCount++] = (byte) ((highBits << 4) | lowBits);
                    escape = EscapeState.NONE;
                    break;
            }
        }

        // Should always be in non-escape state after translating
        if (escape != EscapeState.NONE) {
            throw new BadRequestHttpException(null,
                    "Invalid parameter text as escaping not complete: '" + text.toString() + "'");
        }

        // Decode any final escapes
        if (escapedCount > 0) {
            charIndex = decodeEscapedBytes(escapedBytes, escapedCount, buffer, charIndex, text, state);
        }

        // Return the translated text
        return new String(buffer, 0, charIndex);
    }

    /**
     * Decodes the bytes of consecutive escapes as UTF-8.
     *
     * @param escapedBytes Bytes of the consecutive escapes.
     * @param escapedCount Number of the bytes.
     * @param buffer       Buffer to load the characters.
     * @param charIndex    Index into the buffer to load the characters.
     * @param text         Text being decoded.
     * @param state        {@link ParseState}.
     * @return Index into the buffer after the loaded characters.
     * @throws HttpException If the bytes are not UTF-8.
     */
    private static int decodeEscapedBytes(byte[] escapedBytes, int escapedCount, char[] buffer, int charIndex,
                                          CharSequence text, ParseState state) throws HttpException {

        // Single ASCII character is itself
        if ((escapedCount == 1) && (escapedBytes[0] >= 0)) {
            buffer[charIndex] = (char) escapedBytes[0];
            return charIndex + 1;
        }

        // Decode (never replacing bytes that are not UTF-8 with another character)
        CharsetDecoder decoder = state.utf8Decoder.reset();
        CharBuffer characters = CharBuffer.wrap(buffer, charIndex, buffer.length - charIndex);
        CoderResult result = decoder.decode(ByteBuffer.wrap(escapedBytes, 0, escapedCount), characters, true);
        if (result.isUnderflow()) {
            result = decoder.flush(characters);
        }
        if (!result.isUnderflow()) {
            throw new BadRequestHttpException(null, "Invalid escaping as not UTF-8: '" + text.toString() + "'");
        }
        return characters.position();
    }

    /**
     * Decode the character to the 4 bits as per escaping of HTTP.
     *
     * @param character Character to translate.
     * @return Corresponding 4 bits for character.
     * @throws HttpException If invalid character for escaping.
     */
    private static byte decodeEscapedCharToBits(char character) throws HttpException {

        // Obtain the bits for the character
        int bits;
        if (('0' <= character) && (character <= '9')) {
            bits = character - '0';
        } else if (('A' <= character) && (character <= 'F')) {
            bits = (character - 'A') + 0xA;
        } else if (('a' <= character) && (character <= 'f')) {
            bits = (character - 'a') + 0xA;
        } else {
            // Invalid character for escaping
            throw new BadRequestHttpException(null, "Invalid character for escaping: " + character);
        }

        // Return the bits
        return (byte) bits;
    }

    /**
     * All access via static methods.
     */
    private HttpRequestTokeniser() {
    }

}
