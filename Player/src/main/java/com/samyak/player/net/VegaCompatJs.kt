package com.samyak.player.net

import com.google.gson.Gson

/**
 * Shared JavaScript runtime compatibility layer injected into the headless provider WebView
 * for both `:app` (mobile) and `:television` (Android TV).
 *
 * Implements the `vega-app` `providerContext` contract:
 *  - `cheerio` DOMParser shim with accurate `:contains()`, `:not(:contains())`, descendant
 *    combinators, `:first`/`:last`/`:eq()`, `.next()`/`.prev()` immediate-sibling semantics,
 *    `.closest()`, `.parent()`, `.prop()`, `.attr()`, `.empty()`
 *  - `axios` with `.create()`, `.defaults`, `.interceptors`, `baseURL`, `params`,
 *    `responseType` (`'text'` / `'arraybuffer'`), and WAF clearance cookie cleanup on 403/503/CF
 *  - `kvStore` (`get`, `set`, `delete`, `remove`, `keys`, `clear`)
 *  - `openWebView`, `getCookies`, `getBaseUrl`, `commonHeaders`, `Crypto`, `fetch`
 *  - `providerGlobal`, `require`, and `AbortSignal` shims inside module execution
 */
object VegaCompatJs {

    private val gson = Gson()

    fun buildCompatJs(defaultUserAgent: String, isTv: Boolean = false): String {
        val quotedUa = gson.toJson(defaultUserAgent)
        val uaLower = defaultUserAgent.lowercase()
        val secChUaPlatform = when {
            "windows" in uaLower -> "\"Windows\""
            "macintosh" in uaLower || "mac os" in uaLower -> "\"macOS\""
            "android" in uaLower -> "\"Android\""
            "linux" in uaLower || isTv -> "\"Linux\""
            else -> "\"Android\""
        }
        val secChUaMobile = if ("mobile" in uaLower || ("android" in uaLower && !isTv)) "?1" else "?0"

        return """
            function splitByComma(str) {
                const parts = [];
                let current = "";
                let inQuote = null;
                let parenDepth = 0;
                for (let i = 0; i < str.length; i++) {
                    const char = str[i];
                    if (inQuote) {
                        if (char === inQuote && (i === 0 || str[i - 1] !== '\\')) {
                            inQuote = null;
                        }
                        current += char;
                    } else {
                        if ((char === '"' || char === "'") && (i === 0 || str[i - 1] !== '\\')) {
                            inQuote = char;
                            current += char;
                        } else if (char === '(') {
                            parenDepth++;
                            current += char;
                        } else if (char === ')') {
                            parenDepth--;
                            current += char;
                        } else if (char === ',' && parenDepth === 0) {
                            parts.push(current.trim());
                            current = "";
                        } else {
                            current += char;
                        }
                    }
                }
                if (current) {
                    parts.push(current.trim());
                }
                return parts;
            }

            function normalizeHtmlForDomParser(rawHtml) {
                const str = String(rawHtml || '');
                if (!str || (!str.includes('</p') && !str.includes('</P'))) return str;
                const blockCloseP = /^(address|article|aside|blockquote|center|details|dialog|dir|div|dl|fieldset|figcaption|figure|footer|form|h[1-6]|header|hgroup|hr|li|listing|main|menu|nav|ol|p|pre|section|table|ul)$/i;
                let inP = false;
                let out = '';
                let i = 0;
                const len = str.length;
                while (i < len) {
                    const lt = str.indexOf('<', i);
                    if (lt === -1) {
                        out += str.slice(i);
                        break;
                    }
                    if (lt > i) out += str.slice(i, lt);
                    if (str.startsWith('<!--', lt)) {
                        const end = str.indexOf('-->', lt + 4);
                        const stop = end === -1 ? len : end + 3;
                        out += str.slice(lt, stop);
                        i = stop;
                        continue;
                    }
                    let q = null;
                    let gt = -1;
                    for (let j = lt + 1; j < len; j++) {
                        const ch = str[j];
                        if (q) {
                            if (ch === q) q = null;
                        } else if (ch === '"' || ch === "'") {
                            q = ch;
                        } else if (ch === '>') {
                            gt = j;
                            break;
                        }
                    }
                    if (gt === -1) {
                        out += str.slice(lt);
                        break;
                    }
                    const tag = str.slice(lt, gt + 1);
                    const rawMatch = tag.match(/^<\s*(\/?)\s*([a-zA-Z0-9]+)/);
                    if (!rawMatch) {
                        out += tag;
                        i = gt + 1;
                        continue;
                    }
                    const isClosing = rawMatch[1] === '/';
                    const tagName = rawMatch[2].toLowerCase();
                    if (!isClosing && (tagName === 'script' || tagName === 'style' || tagName === 'textarea')) {
                        const closeRe = new RegExp('</\\s*' + tagName + '\\s*>', 'i');
                        const rest = str.slice(gt + 1);
                        const cm = closeRe.exec(rest);
                        const stop = cm ? gt + 1 + cm.index + cm[0].length : len;
                        out += tag + str.slice(gt + 1, stop);
                        i = stop;
                        continue;
                    }
                    if (tagName === 'p') {
                        if (isClosing) {
                            if (inP) {
                                inP = false;
                                out += tag;
                            }
                            // Drop unmatched </p> so DOMParser does not synthesize empty <p></p>
                        } else {
                            inP = true;
                            out += tag;
                        }
                    } else {
                        if (!isClosing && inP && blockCloseP.test(tagName)) {
                            inP = false;
                        } else if (isClosing && /^(div|section|article|main|aside|header|footer|body|td|th|li|blockquote)$/.test(tagName)) {
                            inP = false;
                        }
                        out += tag;
                    }
                    i = gt + 1;
                }
                return out;
            }

            function splitLeadingCombinatorStep(expr) {
                let paren = 0, bracket = 0, quote = null;
                for (let i = 0; i < expr.length; i++) {
                    const ch = expr[i];
                    if (quote) {
                        if (ch === quote && expr[i - 1] !== '\\') quote = null;
                    } else if (ch === '"' || ch === "'") {
                        quote = ch;
                    } else if (ch === '(') {
                        paren++;
                    } else if (ch === ')') {
                        if (paren > 0) paren--;
                    } else if (ch === '[') {
                        bracket++;
                    } else if (ch === ']') {
                        if (bracket > 0) bracket--;
                    } else if (paren === 0 && bracket === 0) {
                        if (ch === ' ' || ch === '\t' || ch === '\n' || ch === '\r' || ch === '>' || ch === '+' || ch === '~') {
                            return { head: expr.slice(0, i), tail: expr.slice(i) };
                        }
                    }
                }
                return { head: expr, tail: '' };
            }

            function sliceFilteredByPseudo(filteredElements, pseudo, eqIdx) {
                if (pseudo === 'first') return filteredElements.length > 0 ? [filteredElements[0]] : [];
                if (pseudo === 'last') return filteredElements.length > 0 ? [filteredElements[filteredElements.length - 1]] : [];
                if (pseudo.startsWith('eq(')) {
                    const idx = eqIdx < 0 ? filteredElements.length + eqIdx : eqIdx;
                    return (idx >= 0 && idx < filteredElements.length) ? [filteredElements[idx]] : [];
                }
                if (pseudo === 'odd') return filteredElements.filter((_, i) => i % 2 === 1);
                if (pseudo === 'even') return filteredElements.filter((_, i) => i % 2 === 0);
                return filteredElements;
            }

            function applyPostSelectorTail(filteredElements, rawRight, root) {
                const hasLeadingSpace = /^\s/.test(rawRight || "");
                const rightPart = (rawRight || "").trim();
                if (!rightPart) {
                    return filteredElements;
                }
                const firstChar = rightPart[0];
                const isCombinator = hasLeadingSpace || firstChar === '>' || firstChar === '+' || firstChar === '~';
                if (isCombinator) {
                    const finalResults = [];
                    const seen = new Set();
                    const subSelector = (firstChar === '>' || firstChar === '+' || firstChar === '~')
                        ? rightPart.replace(/^[>+~]\s*/, '')
                        : rightPart;
                    const docRoot = root ? (root.ownerDocument || root) : document;
                    if (firstChar === '>' || firstChar === '+' || firstChar === '~') {
                        const split = splitLeadingCombinatorStep(subSelector);
                        const stepSelector = split.head || '*';
                        const nextTail = split.tail;
                        const matchedSteps = [];
                        filteredElements.forEach(el => {
                            if (firstChar === '>') {
                                Array.from(el.children || []).forEach(ch => {
                                    if (safeMatches(ch, stepSelector, docRoot) && !seen.has(ch)) {
                                        seen.add(ch);
                                        matchedSteps.push(ch);
                                    }
                                });
                            } else if (firstChar === '+') {
                                const nxt = el.nextElementSibling;
                                if (nxt && safeMatches(nxt, stepSelector, docRoot) && !seen.has(nxt)) {
                                    seen.add(nxt);
                                    matchedSteps.push(nxt);
                                }
                            } else {
                                let nxt = el.nextElementSibling;
                                while (nxt) {
                                    if (safeMatches(nxt, stepSelector, docRoot) && !seen.has(nxt)) {
                                        seen.add(nxt);
                                        matchedSteps.push(nxt);
                                    }
                                    nxt = nxt.nextElementSibling;
                                }
                            }
                        });
                        return nextTail ? applyPostSelectorTail(matchedSteps, nextTail, root) : matchedSteps;
                    }
                    filteredElements.forEach(el => {
                        const rightElements = safeQuery(el, rightPart);
                        rightElements.forEach(rel => {
                            if (!seen.has(rel)) {
                                seen.add(rel);
                                finalResults.push(rel);
                            }
                        });
                    });
                    return finalResults;
                }
                const pseudoHeadMatch = rightPart.match(/^:(first|last|eq\((-?\d+)\)|odd|even)(?![a-zA-Z0-9_-])(.*)$/);
                if (pseudoHeadMatch) {
                    const sliced = sliceFilteredByPseudo(
                        filteredElements,
                        pseudoHeadMatch[1],
                        pseudoHeadMatch[2] !== undefined ? parseInt(pseudoHeadMatch[2], 10) : -1
                    );
                    return applyPostSelectorTail(sliced, pseudoHeadMatch[3] || "", root);
                }
                if (rightPart.includes(':not(') || rightPart.includes(':contains(') || rightPart.includes(':has(') || /:(first|last|eq\(-?\d+\)|odd|even)(?![a-zA-Z0-9_-])/.test(rightPart)) {
                    const allCandidates = safeQuery(root, '*' + rightPart);
                    const allowed = new Set(allCandidates);
                    return filteredElements.filter(el => allowed.has(el));
                }
                return filteredElements.filter(el => safeMatches(el, rightPart, (root && root.ownerDocument) || root));
            }

            function sortInDocumentOrder(nodes) {
                if (!nodes || nodes.length <= 1) return nodes;
                return nodes.sort((a, b) => {
                    if (a === b) return 0;
                    if (a && a.compareDocumentPosition && b) {
                        const pos = a.compareDocumentPosition(b);
                        if (pos & 4) return -1;
                        if (pos & 2) return 1;
                    }
                    return 0;
                });
            }

            function safeQuery(root, selector) {
                if (!selector || !root) return [];
                const parts = splitByComma(selector);
                if (parts.length > 1) {
                    const needsCustom = selector.includes(':contains') ||
                        selector.includes(':has(') ||
                        /:(first|last|eq\(|odd|even)(?![a-zA-Z0-9_-])/.test(selector) ||
                        parts.some(p => /^[>+~]/.test(p.trim()));
                    if (!needsCustom && root.querySelectorAll) {
                        try {
                            return Array.from(root.querySelectorAll(selector));
                        } catch (e) {}
                    }
                    const results = [];
                    const seen = new Set();
                    parts.forEach(part => {
                        const elms = safeQuery(root, part);
                        elms.forEach(el => {
                            if (!seen.has(el)) {
                                seen.add(el);
                                results.push(el);
                            }
                        });
                    });
                    return sortInDocumentOrder(results);
                }

                selector = selector.trim();
                if (!selector) return [];

                if ((selector[0] === '>' || selector[0] === '+' || selector[0] === '~') && root.nodeType === 1) {
                    return applyPostSelectorTail([root], selector, root.parentNode || root);
                }

                const notContainsRegex = /:not\(:contains\((['"]?)(.*?)\1\)\)/;
                const notMatch = selector.match(notContainsRegex);
                if (notMatch) {
                    const fullMatch = notMatch[0];
                    const excludeText = notMatch[2];
                    const matchIndex = selector.indexOf(fullMatch);
                    let leftPart = selector.substring(0, matchIndex).trim();
                    const rawRight = selector.substring(matchIndex + fullMatch.length);
                    if (!leftPart) leftPart = "*";
                    const leftElements = safeQuery(root, leftPart);
                    const filteredElements = leftElements.filter(el => !(el.textContent || "").includes(excludeText));
                    return applyPostSelectorTail(filteredElements, rawRight, root);
                }

                const containsRegex = /:contains\((['"]?)(.*?)\1\)/;
                const match = selector.match(containsRegex);
                if (match) {
                    const fullMatch = match[0];
                    const searchText = match[2];
                    const matchIndex = selector.indexOf(fullMatch);
                    let leftPart = selector.substring(0, matchIndex).trim();
                    const rawRight = selector.substring(matchIndex + fullMatch.length);
                    if (!leftPart) leftPart = "*";
                    const leftElements = safeQuery(root, leftPart);
                    const filteredElements = leftElements.filter(el => (el.textContent || "").includes(searchText));
                    return applyPostSelectorTail(filteredElements, rawRight, root);
                }

                const hasIdx = selector.indexOf(':has(');
                if (hasIdx !== -1) {
                    let depth = 0, quote = null, endIdx = -1;
                    for (let i = hasIdx + 5; i < selector.length; i++) {
                        const ch = selector[i];
                        if (quote) {
                            if (ch === quote && selector[i - 1] !== '\\') quote = null;
                        } else if (ch === '"' || ch === "'") {
                            quote = ch;
                        } else if (ch === '(') {
                            depth++;
                        } else if (ch === ')') {
                            if (depth === 0) {
                                endIdx = i;
                                break;
                            }
                            depth--;
                        }
                    }
                    if (endIdx !== -1) {
                        const leftPart = selector.substring(0, hasIdx).trim() || "*";
                        const innerSel = selector.substring(hasIdx + 5, endIdx).trim();
                        const rawRight = selector.substring(endIdx + 1);
                        const leftElements = safeQuery(root, leftPart);
                        const filteredElements = leftElements.filter(el => safeQuery(el, innerSel).length > 0);
                        return applyPostSelectorTail(filteredElements, rawRight, root);
                    }
                }

                const eqMatch = selector.match(/^(.*?):(first|last|eq\((-?\d+)\)|odd|even)(?![a-zA-Z0-9_-])(.*)$/);
                if (eqMatch) {
                    const baseSel = eqMatch[1].trim() || "*";
                    const pseudo = eqMatch[2];
                    const eqIdx = eqMatch[3] !== undefined ? parseInt(eqMatch[3], 10) : -1;
                    const rawRight = eqMatch[4] || "";
                    const baseEls = safeQuery(root, baseSel);
                    const picked = sliceFilteredByPseudo(baseEls, pseudo, eqIdx);
                    return applyPostSelectorTail(picked, rawRight, root);
                }

                try {
                    return root.querySelectorAll ? Array.from(root.querySelectorAll(selector)) : [];
                } catch (e) {
                    console.warn("Failed querySelectorAll for selector:", selector, e);
                    return [];
                }
            }

            function safeMatches(el, selector, doc) {
                if (!el || el.nodeType !== 1 || !selector) return false;
                try {
                    const parts = splitByComma(selector);
                    if (parts.length > 1) {
                        return parts.some(p => safeMatches(el, p, doc));
                    }
                    if (!selector.includes(':contains') && !selector.includes(':has(') && !/:(first|last|eq\(|odd|even)(?![a-zA-Z0-9_-])/.test(selector)) {
                        return el.matches(selector);
                    }
                    const simpleContainsRegex = /^([^:\s]+):contains\((['"]?)(.*?)\2\)${'$'}/;
                    const match = selector.trim().match(simpleContainsRegex);
                    if (match) {
                        const baseSelector = match[1];
                        const text = match[3];
                        return el.matches(baseSelector) && (el.textContent || "").includes(text);
                    }
                    let rootNode = el;
                    while (rootNode.parentNode) {
                        rootNode = rootNode.parentNode;
                    }
                    const searchRoot = (rootNode && rootNode.nodeType === 9)
                        ? rootNode
                        : (rootNode && rootNode.nodeType === 1 ? rootNode : (doc || el.ownerDocument || document));
                    const allMatched = safeQuery(searchRoot, selector);
                    return allMatched.includes(el);
                } catch (e) {
                    return false;
                }
            }

            window.process = window.process || { env: {} };
            window.global = window.global || window;
            window.self = window.self || window;

            window.atob = window.atob || function(str) {
                return window.AndroidBridge.atob(str);
            };
            window.btoa = window.btoa || function(str) {
                return window.AndroidBridge.btoa(str);
            };

            window.__vegaBase64ToArrayBuffer = function(b64) {
                const rawBin = atob(String(b64 || ''));
                const bytes = new Uint8Array(rawBin.length);
                for (let i = 0; i < rawBin.length; i++) {
                    bytes[i] = rawBin.charCodeAt(i);
                }
                return bytes.buffer;
            };

            if (typeof window.Buffer === 'undefined') {
                const __vegaFromBytes = function(bytes) {
                    const arr = new Uint8Array(bytes || 0);
                    arr.__isVegaBuffer = true;
                    return arr;
                };
                const __vegaBuffer = function(arg, encodingOrOffset, length) {
                    if (typeof arg === 'number') {
                        return __vegaFromBytes(arg);
                    }
                    return __vegaBuffer.from(arg, encodingOrOffset, length);
                };
                __vegaBuffer.isBuffer = function(obj) {
                    return !!(obj && (obj.__isVegaBuffer || obj instanceof Uint8Array));
                };
                __vegaBuffer.alloc = function(size, fill) {
                    const b = __vegaFromBytes(Math.max(0, size | 0));
                    if (fill !== undefined) {
                        const byteVal = typeof fill === 'number' ? (fill & 0xff) : (String(fill).charCodeAt(0) & 0xff);
                        b.fill(byteVal);
                    }
                    return b;
                };
                __vegaBuffer.allocUnsafe = function(size) {
                    return __vegaFromBytes(Math.max(0, size | 0));
                };
                __vegaBuffer.from = function(input, encodingOrOffset, length) {
                    if (typeof input === 'string') {
                        const enc = String(encodingOrOffset || 'utf8').toLowerCase();
                        if (enc === 'base64' || enc === 'base64url') {
                            const norm = input.replace(/-/g, '+').replace(/_/g, '/');
                            const rawBin = atob(norm);
                            const out = __vegaFromBytes(rawBin.length);
                            for (let i = 0; i < rawBin.length; i++) out[i] = rawBin.charCodeAt(i);
                            return out;
                        }
                        if (enc === 'hex') {
                            const clean = input.replace(/[^0-9a-fA-F]/g, '');
                            const out = __vegaFromBytes(Math.floor(clean.length / 2));
                            for (let i = 0; i < out.length; i++) out[i] = parseInt(clean.substr(i * 2, 2), 16);
                            return out;
                        }
                        if (enc === 'latin1' || enc === 'binary' || enc === 'ascii') {
                            const out = __vegaFromBytes(input.length);
                            for (let i = 0; i < input.length; i++) out[i] = input.charCodeAt(i) & 0xff;
                            return out;
                        }
                        const encoded = new TextEncoder().encode(input);
                        const out = __vegaFromBytes(encoded.length);
                        out.set(encoded);
                        return out;
                    }
                    if (input instanceof ArrayBuffer) {
                        const offset = encodingOrOffset || 0;
                        const view = length !== undefined ? new Uint8Array(input, offset, length) : new Uint8Array(input, offset);
                        const out = __vegaFromBytes(view.length);
                        out.set(view);
                        return out;
                    }
                    if (ArrayBuffer.isView(input)) {
                        const view = new Uint8Array(input.buffer, input.byteOffset, input.byteLength);
                        const out = __vegaFromBytes(view.length);
                        out.set(view);
                        return out;
                    }
                    if (Array.isArray(input)) {
                        const out = __vegaFromBytes(input.length);
                        for (let i = 0; i < input.length; i++) out[i] = input[i] & 0xff;
                        return out;
                    }
                    return __vegaFromBytes(0);
                };
                __vegaBuffer.concat = function(list, totalLength) {
                    const bufs = (list || []).map(item => __vegaBuffer.isBuffer(item) ? item : __vegaBuffer.from(item));
                    let len = 0;
                    if (typeof totalLength === 'number') {
                        len = totalLength;
                    } else {
                        for (let i = 0; i < bufs.length; i++) len += bufs[i].length;
                    }
                    const out = __vegaFromBytes(len);
                    let pos = 0;
                    for (let i = 0; i < bufs.length; i++) {
                        if (pos >= len) break;
                        const chunk = bufs[i];
                        const sliceLen = Math.min(chunk.length, len - pos);
                        out.set(sliceLen < chunk.length ? chunk.subarray(0, sliceLen) : chunk, pos);
                        pos += sliceLen;
                    }
                    return out;
                };
                __vegaBuffer.byteLength = function(input, encoding) {
                    return __vegaBuffer.from(input, encoding).length;
                };
                const __origU8ToString = Uint8Array.prototype.toString;
                Uint8Array.prototype.toString = function(encoding, start, end) {
                    if (typeof encoding === 'string') {
                        const enc = encoding.toLowerCase();
                        const view = (start !== undefined || end !== undefined) ? this.subarray(start || 0, end) : this;
                        if (enc === 'base64' || enc === 'base64url') {
                            let bin = '';
                            for (let i = 0; i < view.length; i++) bin += String.fromCharCode(view[i]);
                            let b64 = btoa(bin);
                            if (enc === 'base64url') b64 = b64.replace(/\+/g, '-').replace(/\//g, '_').replace(/=+${'$'}/, '');
                            return b64;
                        }
                        if (enc === 'hex') {
                            let hex = '';
                            for (let i = 0; i < view.length; i++) hex += (view[i] < 16 ? '0' : '') + view[i].toString(16);
                            return hex;
                        }
                        if (enc === 'latin1' || enc === 'binary' || enc === 'ascii') {
                            let bin = '';
                            for (let i = 0; i < view.length; i++) bin += String.fromCharCode(view[i]);
                            return bin;
                        }
                        return new TextDecoder('utf-8').decode(view);
                    }
                    return __origU8ToString.call(this);
                };
                window.Buffer = __vegaBuffer;
            }

            window.vegaModules = window.vegaModules || {};
            window.__vegaProviderGlobals = window.__vegaProviderGlobals || {};

            window.__vegaGetProviderGlobal = function(providerValue) {
                const key = String(providerValue || '_default');
                if (!window.__vegaProviderGlobals[key]) {
                    window.__vegaProviderGlobals[key] = {};
                }
                return window.__vegaProviderGlobals[key];
            };

            window.__vegaCreateSignal = function() {
                return {
                    aborted: false,
                    reason: undefined,
                    onabort: null,
                    addEventListener: function() {},
                    removeEventListener: function() {},
                    dispatchEvent: function() { return true; }
                };
            };

            window.__vegaRequire = function(id) {
                const mod = String(id || '').trim();
                if (mod === 'axios') return window.providerContext.axios;
                if (mod === 'cheerio') return window.providerContext.cheerio;
                if (mod === 'expo-crypto' || mod === 'crypto' || mod === 'node:crypto') return window.Crypto;
                if (mod === 'buffer' || mod === 'node:buffer') return { Buffer: window.Buffer };
                if (mod === 'url' || mod === 'node:url') return { URL: window.URL, URLSearchParams: window.URLSearchParams };
                return {};
            };

            window.__vegaExecModule = function(providerValue, moduleName, base64Js) {
                const exports = {};
                const module = { exports: exports };
                const pGlobal = window.__vegaGetProviderGlobal(providerValue);
                window.providerGlobal = pGlobal;
                let execOk = true;
                try {
                    const rawBin = atob(base64Js);
                    let decodedJs;
                    try {
                        const bytes = new Uint8Array(rawBin.length);
                        for (let bi = 0; bi < rawBin.length; bi++) bytes[bi] = rawBin.charCodeAt(bi);
                        decodedJs = new TextDecoder('utf-8').decode(bytes);
                    } catch (decErr) {
                        decodedJs = rawBin;
                    }
                    const runnerFn = new Function(
                        'exports',
                        'module',
                        'require',
                        'providerGlobal',
                        'fetch',
                        'AbortController',
                        'global',
                        'self',
                        decodedJs
                    );
                    runnerFn(
                        exports,
                        module,
                        window.__vegaRequire,
                        pGlobal,
                        window.fetch,
                        window.AbortController,
                        window,
                        window
                    );
                } catch (e) {
                    execOk = false;
                    console.error("Error executing " + providerValue + "/" + moduleName + ":", e);
                }
                if (!window.vegaModules) window.vegaModules = {};
                if (!window.vegaModules[providerValue]) window.vegaModules[providerValue] = {};
                if (!execOk) {
                    delete window.vegaModules[providerValue][moduleName];
                    return 'error';
                }
                let moduleExports = module.exports;
                if (moduleExports && moduleExports.__esModule && moduleExports.default) {
                    if (typeof moduleExports.default === 'object' && moduleExports.default !== null) {
                        moduleExports = Object.assign({}, moduleExports, moduleExports.default);
                    }
                }
                window.vegaModules[providerValue][moduleName] = moduleExports || {};
                return 'ok';
            };

            window.__vegaResolveExport = function(mod, preferredNames, allowAnyFunction) {
                if (!mod) return null;
                if (typeof mod === 'function') return mod;
                const names = Array.isArray(preferredNames) ? preferredNames : [preferredNames];
                for (let i = 0; i < names.length; i++) {
                    const name = names[i];
                    if (typeof mod[name] === 'function') return mod[name];
                    if (mod.default && typeof mod.default[name] === 'function') return mod.default[name];
                }
                if (mod.default && typeof mod.default === 'function') return mod.default;
                if (allowAnyFunction) {
                    const keys = Object.keys(mod);
                    for (let i = 0; i < keys.length; i++) {
                        if (keys[i] !== 'default' && typeof mod[keys[i]] === 'function') {
                            return mod[keys[i]];
                        }
                    }
                }
                return null;
            };

            window.__vegaMakeLocalContext = function(providerValue) {
                const pv = String(providerValue || '');
                const baseCtx = window.providerContext || {};
                const localCtx = Object.assign({}, baseCtx, {
                    providerValue: pv,
                    getBaseUrl: async function(name) {
                        return window.AndroidBridge.getBaseUrl(name || pv);
                    }
                });
                return localCtx;
            };

            const __vegaCrypto = {
                digestStringAsync: async function(algorithm, data) {
                    return window.AndroidBridge.digestString(algorithm, String(data || ''));
                },
                digest: async function(algorithm, data) {
                    const bytes = (data instanceof ArrayBuffer)
                        ? new Uint8Array(data)
                        : (ArrayBuffer.isView(data) ? new Uint8Array(data.buffer, data.byteOffset, data.byteLength) : new TextEncoder().encode(String(data || '')));
                    if (window.crypto && window.crypto.subtle && typeof window.crypto.subtle.digest === 'function') {
                        return await window.crypto.subtle.digest(algorithm, bytes);
                    }
                    let bin = '';
                    for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
                    const hex = await __vegaCrypto.digestStringAsync(algorithm, bin);
                    const out = new Uint8Array(Math.floor(hex.length / 2));
                    for (let i = 0; i < out.length; i++) out[i] = parseInt(hex.substr(i * 2, 2), 16);
                    return out.buffer;
                },
                getRandomValues: function(typedArray) {
                    if (window.crypto && typeof window.crypto.getRandomValues === 'function') {
                        return window.crypto.getRandomValues(typedArray);
                    }
                    for (let i = 0; i < typedArray.length; i++) typedArray[i] = Math.floor(Math.random() * 256);
                    return typedArray;
                },
                randomUUID: function() {
                    const hex = '0123456789abcdef';
                    let uuid = '';
                    for (let i = 0; i < 36; i++) {
                        if (i === 8 || i === 13 || i === 18 || i === 23) uuid += '-';
                        else if (i === 14) uuid += '4';
                        else uuid += hex[Math.floor(Math.random() * 16)];
                    }
                    return uuid;
                },
                CryptoDigestAlgorithm: {
                    SHA1: 'SHA-1',
                    SHA256: 'SHA-256',
                    SHA384: 'SHA-384',
                    SHA512: 'SHA-512',
                    MD5: 'MD5'
                },
                CryptoEncoding: { HEX: 'hex', BASE64: 'base64' }
            };
            if (typeof window.Crypto === 'undefined') {
                window.Crypto = __vegaCrypto;
            } else {
                Object.keys(__vegaCrypto).forEach(function(k) {
                    if (window.Crypto[k] === undefined) {
                        window.Crypto[k] = __vegaCrypto[k];
                    }
                });
            }

            window.__vegaPrepareBodyAndHeaders = function(rawData, headersObj) {
                const hdrs = Object.assign({}, headersObj || {});
                let bodyStr = null;
                if (rawData !== null && rawData !== undefined) {
                    if (typeof URLSearchParams !== 'undefined' && rawData instanceof URLSearchParams) {
                        bodyStr = rawData.toString();
                        const hasCt = Object.keys(hdrs).some(k => k.toLowerCase() === 'content-type');
                        if (!hasCt) {
                            hdrs['Content-Type'] = 'application/x-www-form-urlencoded;charset=UTF-8';
                        }
                    } else if (typeof rawData === 'string') {
                        bodyStr = rawData;
                    } else if (rawData instanceof ArrayBuffer || ArrayBuffer.isView(rawData)) {
                        const view = rawData instanceof ArrayBuffer
                            ? new Uint8Array(rawData)
                            : new Uint8Array(rawData.buffer, rawData.byteOffset, rawData.byteLength);
                        bodyStr = new TextDecoder('utf-8').decode(view);
                    } else {
                        bodyStr = JSON.stringify(rawData);
                    }
                }
                return { body: bodyStr, headers: hdrs };
            };

            window.__vegaHttpReqCounter = window.__vegaHttpReqCounter || 0;
            window.__vegaHttpPending = window.__vegaHttpPending || {};
            window.__vegaOnHttpFetch = function(reqId, b64Json) {
                const entry = window.__vegaHttpPending[reqId];
                if (!entry) return;
                delete window.__vegaHttpPending[reqId];
                try {
                    const rawBin = atob(b64Json);
                    let text = rawBin;
                    try {
                        const bytes = new Uint8Array(rawBin.length);
                        for (let i = 0; i < rawBin.length; i++) bytes[i] = rawBin.charCodeAt(i);
                        text = new TextDecoder('utf-8').decode(bytes);
                    } catch (_) {}
                    entry.resolve(text);
                } catch (err) {
                    entry.reject(err);
                }
            };
            window.__vegaPageTemplates = window.__vegaPageTemplates || {};
            window.__vegaNormalizeBaseKey = function(u) {
                return u.origin + u.pathname.replace(/\/+$/, '');
            };
            window.__vegaResolvePaginationUrl = function(rawUrl, method) {
                if (String(method || 'GET').toUpperCase() !== 'GET') return rawUrl;
                try {
                    const u = new URL(rawUrl);
                    const pageParam = u.searchParams.get('page');
                    if (!pageParam) return rawUrl;
                    const pageNum = parseInt(pageParam, 10);
                    if (!(pageNum > 1) || String(pageNum) !== pageParam.trim()) return rawUrl;
                    if (Array.from(u.searchParams.keys()).length !== 1) return rawUrl;
                    const tpl = window.__vegaPageTemplates[window.__vegaNormalizeBaseKey(u)];
                    if (!tpl) return rawUrl;
                    return tpl.replace('{page}', String(pageNum));
                } catch (_) {
                    return rawUrl;
                }
            };
            window.__vegaLearnPaginationFromHtml = function(requestedUrl, responseStr) {
                try {
                    const parsed = JSON.parse(responseStr);
                    const body = parsed && parsed.body;
                    if (typeof body !== 'string' || body.indexOf('rel=') === -1) return;
                    const finalUrl = (parsed && parsed.url) || requestedUrl;
                    const base = new URL(finalUrl);
                    if (base.searchParams.has('page')) return;
                    const tagRegex = /<(?:a|link)\b[^>]*\brel\s*=\s*["']next["'][^>]*>/gi;
                    let match;
                    while ((match = tagRegex.exec(body)) !== null) {
                        const hrefMatch = match[0].match(/\bhref\s*=\s*["']([^"']+)["']/i);
                        if (!hrefMatch || !hrefMatch[1]) continue;
                        const nextU = new URL(hrefMatch[1], finalUrl);
                        if (nextU.origin !== base.origin || nextU.searchParams.has('page')) continue;
                        const basePath = base.pathname.replace(/\/+$/, '');
                        const nextPath = nextU.pathname.replace(/\/+$/, '');
                        if (nextPath.indexOf(basePath + '/') === 0 && /\/2$/.test(nextPath)) {
                            const template = nextU.origin + nextPath.slice(0, -1) + '{page}' + nextU.search;
                            window.__vegaPageTemplates[base.origin + basePath] = template;
                            try {
                                const reqU = new URL(requestedUrl);
                                if (reqU.origin === base.origin && !reqU.searchParams.has('page')) {
                                    window.__vegaPageTemplates[window.__vegaNormalizeBaseKey(reqU)] = template;
                                }
                            } catch (_) {}
                            return;
                        }
                    }
                } catch (_) {}
            };
            window.__vegaHttpFetch = function(url, method, headersJson, bodyData) {
                const effectiveUrl = window.__vegaResolvePaginationUrl(url, method);
                const isGet = String(method || 'GET').toUpperCase() === 'GET';
                let p;
                if (window.AndroidBridge && typeof window.AndroidBridge.httpFetchAsync === 'function') {
                    p = new Promise(function(resolve, reject) {
                        const reqId = 'hf_' + (++window.__vegaHttpReqCounter);
                        window.__vegaHttpPending[reqId] = { resolve: resolve, reject: reject };
                        try {
                            window.AndroidBridge.httpFetchAsync(reqId, effectiveUrl, method, headersJson, bodyData);
                        } catch (err) {
                            delete window.__vegaHttpPending[reqId];
                            reject(err);
                        }
                    });
                } else {
                    p = Promise.resolve(window.AndroidBridge.httpFetch(effectiveUrl, method, headersJson, bodyData));
                }
                if (!isGet) return p;
                return p.then(function(resStr) {
                    window.__vegaLearnPaginationFromHtml(effectiveUrl, resStr);
                    return resStr;
                });
            };

            window.__vegaOpenWebViewPending = window.__vegaOpenWebViewPending || {};
            window.__vegaOnOpenWebView = function(reqId, b64Json) {
                const entry = window.__vegaOpenWebViewPending[reqId];
                if (!entry) return;
                delete window.__vegaOpenWebViewPending[reqId];
                try {
                    const rawBin = atob(b64Json);
                    let text = rawBin;
                    try {
                        const bytes = new Uint8Array(rawBin.length);
                        for (let i = 0; i < rawBin.length; i++) bytes[i] = rawBin.charCodeAt(i);
                        text = new TextDecoder('utf-8').decode(bytes);
                    } catch (_) {}
                    entry.resolve(text);
                } catch (err) {
                    entry.reject(err);
                }
            };
            window.__vegaOpenWebView = function(url, optionsJson) {
                if (window.AndroidBridge && typeof window.AndroidBridge.openWebViewAsync === 'function') {
                    return new Promise(function(resolve, reject) {
                        const reqId = 'wv_' + (++window.__vegaHttpReqCounter);
                        window.__vegaOpenWebViewPending[reqId] = { resolve: resolve, reject: reject };
                        try {
                            window.AndroidBridge.openWebViewAsync(reqId, url, optionsJson);
                        } catch (err) {
                            delete window.__vegaOpenWebViewPending[reqId];
                            reject(err);
                        }
                    });
                }
                return Promise.resolve(window.AndroidBridge.openWebView(url, optionsJson));
            };

            window.fetch = async function(url, options) {
                try {
                    if (typeof url === 'string' && !url.startsWith('http')) {
                        if (url.startsWith('//')) {
                            url = 'https:' + url;
                        } else if (url.startsWith('/')) {
                            url = window.location.origin + url;
                        }
                    }

                    let method = 'GET';
                    let headers = {};
                    let data = null;

                    if (options) {
                        method = options.method || 'GET';
                        if (options.headers) {
                            if (options.headers instanceof Headers) {
                                options.headers.forEach((value, key) => {
                                    headers[key] = value;
                                });
                            } else if (typeof options.headers === 'object') {
                                headers = Object.assign({}, options.headers);
                            }
                        }
                        data = options.body;
                        if (options.redirect === 'manual') {
                            headers['x-max-redirects'] = '0';
                        }
                    }

                    const prepared = window.__vegaPrepareBodyAndHeaders(data, headers);
                    const responseStr = await window.__vegaHttpFetch(
                        url,
                        method,
                        JSON.stringify(prepared.headers),
                        prepared.body
                    );

                    const responseObj = JSON.parse(responseStr);
                    const bodyText = responseObj.body || '';
                    const responseHeaders = new Headers();
                    if (responseObj.headers) {
                        for (const [k, v] of Object.entries(responseObj.headers)) {
                            if (Array.isArray(v)) {
                                v.forEach(item => responseHeaders.append(k, item));
                            } else if (v !== null && v !== undefined) {
                                responseHeaders.set(k, String(v));
                            }
                        }
                    }

                    const finalUrl = responseObj.url || url;
                    return {
                        ok: responseObj.status >= 200 && responseObj.status < 300,
                        status: responseObj.status,
                        statusText: responseObj.status >= 200 && responseObj.status < 300 ? 'OK' : 'Error',
                        headers: responseHeaders,
                        url: finalUrl,
                        redirected: !!(responseObj.url && responseObj.url !== url),
                        text: async () => bodyText,
                        json: async () => JSON.parse(bodyText),
                        arrayBuffer: async () => new TextEncoder().encode(bodyText).buffer,
                        blob: async () => new Blob([bodyText]),
                        clone: function() { return Object.assign({}, this); }
                    };
                } catch (e) {
                    console.error("fetch failed via AndroidBridge:", e);
                    throw new TypeError('Failed to fetch: ' + (e.message || e));
                }
            };

            function buildAxiosInstance(defaultConfig) {
                const baseCfg = Object.assign({
                    headers: { common: {}, get: {}, post: {} }
                }, defaultConfig || {});

                const reqInterceptors = [];
                const resInterceptors = [];

                const instance = async function(configOrUrl, config) {
                    let cfg = {};
                    if (typeof configOrUrl === 'string') {
                        cfg = Object.assign({}, config || {}, { url: configOrUrl });
                    } else if (configOrUrl && typeof configOrUrl === 'object') {
                        cfg = Object.assign({}, configOrUrl);
                    }

                    const mergedHeaders = Object.assign(
                        {},
                        (baseCfg.headers && baseCfg.headers.common) || {},
                        baseCfg.headers || {},
                        cfg.headers || {}
                    );
                    delete mergedHeaders.common;
                    delete mergedHeaders.get;
                    delete mergedHeaders.post;

                    cfg = Object.assign({}, baseCfg, cfg, { headers: mergedHeaders });
                    for (let i = 0; i < reqInterceptors.length; i++) {
                        const pair = reqInterceptors[i];
                        if (pair && typeof pair.fulfilled === 'function') {
                            cfg = await pair.fulfilled(cfg);
                        }
                    }

                    let url = cfg.url || "";
                    const effectiveBaseUrl = cfg.baseURL || baseCfg.baseURL || "";
                    if (effectiveBaseUrl && !/^https?:/i.test(url)) {
                        url = effectiveBaseUrl.replace(/\/+${'$'}/, '') + '/' + String(url).replace(/^\/+/, '');
                    }

                    const method = (cfg.method || "GET").toUpperCase();
                    const headers = Object.assign({}, cfg.headers || {});
                    const data = cfg.data !== undefined ? cfg.data : null;

                    if (cfg.maxRedirects === 0 || cfg.maxRedirects === '0') {
                        headers['x-max-redirects'] = '0';
                    }

                    const params = cfg.params || {};
                    if (typeof params === 'object' && Object.keys(params).length > 0) {
                        const separator = url.includes('?') ? '&' : '?';
                        const queryParts = [];
                        for (const [k, v] of Object.entries(params)) {
                            if (v !== null && v !== undefined) {
                                queryParts.push(encodeURIComponent(k) + '=' + encodeURIComponent(String(v)));
                            }
                        }
                        if (queryParts.length > 0) {
                            url = url + separator + queryParts.join('&');
                        }
                    }

                    try {
                        const prepared = window.__vegaPrepareBodyAndHeaders(data, headers);
                        if (cfg.responseType === 'arraybuffer') {
                            prepared.headers['x-response-type'] = 'arraybuffer';
                        }
                        const responseStr = await window.__vegaHttpFetch(
                            url,
                            method,
                            JSON.stringify(prepared.headers),
                            prepared.body
                        );
                        const parsedRes = JSON.parse(responseStr);
                        const rawBody = parsedRes.body || '';

                        let responseData = rawBody;
                        if (cfg.responseType === 'arraybuffer') {
                            responseData = parsedRes.bodyBase64
                                ? window.__vegaBase64ToArrayBuffer(parsedRes.bodyBase64)
                                : new TextEncoder().encode(rawBody).buffer;
                        } else if (cfg.responseType !== 'text') {
                            try {
                                responseData = rawBody ? JSON.parse(rawBody) : '';
                            } catch (e) {
                                responseData = rawBody;
                            }
                        }

                        const resolvedUrl = parsedRes.url || url;
                        const respHeaders = parsedRes.headers || {};
                        const reqCfg = Object.assign({}, cfg, { url: resolvedUrl });

                        if (parsedRes.status === 403 || parsedRes.status === 503 ||
                            String(respHeaders['cf-mitigated'] || '').toLowerCase() === 'challenge' ||
                            (typeof rawBody === 'string' && /<title>\s*just a moment/i.test(rawBody))) {
                            try {
                                if (window.AndroidBridge && window.AndroidBridge.evictWafCookies) {
                                    window.AndroidBridge.evictWafCookies(resolvedUrl);
                                }
                            } catch (e) {}
                        }

                        const validateStatus = cfg.validateStatus || (status => status >= 200 && status < 300);
                        if (!validateStatus(parsedRes.status)) {
                            const err = new Error(
                                'Request failed with status code ' + parsedRes.status + ': ' +
                                (typeof responseData === 'string' ? responseData.substring(0, 100) : '')
                            );
                            err.status = parsedRes.status;
                            err.isAxiosError = true;
                            err.config = reqCfg;
                            err.response = {
                                data: responseData,
                                status: parsedRes.status,
                                statusText: parsedRes.statusText || '',
                                headers: respHeaders,
                                config: reqCfg
                            };
                            throw err;
                        }

                        let respObj = {
                            data: responseData,
                            status: parsedRes.status,
                            statusText: parsedRes.statusText || '',
                            headers: respHeaders,
                            config: reqCfg,
                            url: resolvedUrl,
                            request: {
                                url: url,
                                responseURL: resolvedUrl,
                                res: { responseUrl: resolvedUrl }
                            }
                        };

                        for (let i = 0; i < resInterceptors.length; i++) {
                            const pair = resInterceptors[i];
                            if (pair && typeof pair.fulfilled === 'function') {
                                respObj = await pair.fulfilled(respObj);
                            }
                        }
                        return respObj;
                    } catch (e) {
                        for (let i = 0; i < resInterceptors.length; i++) {
                            const pair = resInterceptors[i];
                            if (pair && typeof pair.rejected === 'function') {
                                try {
                                    return await pair.rejected(e);
                                } catch (nextErr) {
                                    e = nextErr;
                                }
                            }
                        }
                        if (e && e.response && (e.response.status === 404 || e.response.status === 403)) {
                            console.warn("axios fetch failed (" + e.response.status + "):", e.message || e);
                        } else {
                            console.error("axios fetch failed:", e);
                        }
                        throw e;
                    }
                };

                instance.defaults = baseCfg;
                instance.interceptors = {
                    request: {
                        use: function(fulfilled, rejected) {
                            reqInterceptors.push({ fulfilled, rejected });
                            return reqInterceptors.length - 1;
                        },
                        eject: function(id) { reqInterceptors[id] = null; }
                    },
                    response: {
                        use: function(fulfilled, rejected) {
                            resInterceptors.push({ fulfilled, rejected });
                            return resInterceptors.length - 1;
                        },
                        eject: function(id) { resInterceptors[id] = null; }
                    }
                };
                instance.get = (url, config) => instance(url, Object.assign({}, config, { method: 'GET' }));
                instance.post = (url, data, config) => instance(url, Object.assign({}, config, { method: 'POST', data }));
                instance.put = (url, data, config) => instance(url, Object.assign({}, config, { method: 'PUT', data }));
                instance.delete = (url, config) => instance(url, Object.assign({}, config, { method: 'DELETE' }));
                instance.head = (url, config) => instance(url, Object.assign({}, config, { method: 'HEAD' }));
                instance.patch = (url, data, config) => instance(url, Object.assign({}, config, { method: 'PATCH', data }));
                instance.request = (config) => instance(config);
                instance.create = (cfg) => buildAxiosInstance(Object.assign({}, baseCfg, cfg || {}));
                return instance;
            }

            window.providerContext = {
                providerValue: '',
                getBaseUrl: async function(name) {
                    return window.AndroidBridge.getBaseUrl(name || window.providerContext.providerValue || '');
                },
                getCookies: async function(url) {
                    try {
                        if (!url) return {};
                        const res = window.AndroidBridge.getCookies(String(url));
                        return res ? JSON.parse(res) : {};
                    } catch (e) {
                        return {};
                    }
                },
                openWebView: async function(url, options) {
                    try {
                        const optStr = options ? JSON.stringify(options) : "{}";
                        const res = await window.__vegaOpenWebView(String(url || ''), optStr);
                        return JSON.parse(res);
                    } catch (e) {
                        console.warn("openWebView error:", e);
                        return { data: "", cookies: "", cookie: "", cookieMap: {}, userAgent: $quotedUa, url: url || "" };
                    }
                },
                kvStore: {
                    get: async function(key) {
                        try {
                            const val = window.AndroidBridge.kvGet(String(key));
                            if (val === null || val === undefined || val === '') return undefined;
                            try { return JSON.parse(val); } catch (e) { return val; }
                        } catch (e) { return undefined; }
                    },
                    set: async function(key, val) {
                        try {
                            if (val === undefined) {
                                window.AndroidBridge.kvDelete(String(key));
                                return;
                            }
                            window.AndroidBridge.kvSet(String(key), JSON.stringify(val));
                        } catch (e) {}
                    },
                    delete: async function(key) {
                        try { window.AndroidBridge.kvDelete(String(key)); } catch (e) {}
                    },
                    remove: async function(key) {
                        try { window.AndroidBridge.kvDelete(String(key)); } catch (e) {}
                    },
                    keys: async function() {
                        try {
                            const raw = window.AndroidBridge.kvKeys ? window.AndroidBridge.kvKeys() : '[]';
                            return JSON.parse(raw || '[]');
                        } catch (e) { return []; }
                    },
                    clear: async function() {
                        try { window.AndroidBridge.kvClear(); } catch (e) {}
                    }
                },
                axios: buildAxiosInstance({}),
                fetch: window.fetch,
                Crypto: window.Crypto,
                Buffer: window.Buffer,
                cheerio: {
                    load: function(html) {
                        function extractBalancedJsonObject(text, startIdx) {
                            let depth = 0;
                            let inString = false;
                            let escaped = false;
                            for (let i = startIdx; i < text.length; i++) {
                                const ch = text[i];
                                if (inString) {
                                    if (escaped) {
                                        escaped = false;
                                    } else if (ch === '\\') {
                                        escaped = true;
                                    } else if (ch === '"') {
                                        inString = false;
                                    }
                                } else {
                                    if (ch === '"') {
                                        inString = true;
                                    } else if (ch === '{') {
                                        depth++;
                                    } else if (ch === '}') {
                                        depth--;
                                        if (depth === 0) {
                                            return text.slice(startIdx, i + 1);
                                        }
                                    }
                                }
                            }
                            return null;
                        }

                        function normalizeLinkKey(rawHref) {
                            if (!rawHref) return '';
                            return String(rawHref).replace(/^https?:\/\/[^/]+/i, '').split('#')[0].split('?')[0];
                        }

                        function hydrateSkeletonLinksFromEmbeddedJson(doc) {
                            const anchors = doc.querySelectorAll('a[href]');
                            if (!anchors || anchors.length === 0) return;
                            const skeletonMap = new Map();
                            for (let i = 0; i < anchors.length; i++) {
                                const a = anchors[i];
                                if (a.querySelector('img')) continue;
                                const rawHref = (a.getAttribute('href') || '').trim();
                                if (!rawHref || rawHref.charAt(0) === '#' || /^(?:javascript|mailto):/i.test(rawHref)) continue;
                                const keys = [rawHref];
                                const pathKey = normalizeLinkKey(rawHref);
                                if (pathKey && pathKey.length > 1 && pathKey !== rawHref) {
                                    keys.push(pathKey);
                                }
                                for (let k = 0; k < keys.length; k++) {
                                    const key = keys[k];
                                    let list = skeletonMap.get(key);
                                    if (!list) {
                                        list = [];
                                        skeletonMap.set(key, list);
                                    }
                                    list.push(a);
                                }
                            }
                            if (skeletonMap.size < 3) return;

                            const sampleKeys = Array.from(skeletonMap.keys())
                                .sort(function(a, b) { return b.length - a.length; })
                                .slice(0, 5);
                            const scripts = doc.querySelectorAll('script');
                            const videoExtRe = /\.(?:mp4|m3u8|webm|ts|mov|avi)(?:[?#]|$)/i;
                            const imgExtRe = /\.(?:jpe?g|png|webp|avif|gif)(?:[?#]|$)/i;
                            const highImgKeyRe = /image|poster/i;
                            const midImgKeyRe = /img|thumb|cover|pic/i;

                            for (let sIdx = 0; sIdx < scripts.length && skeletonMap.size > 0; sIdx++) {
                                const sc = scripts[sIdx];
                                if (sc.hasAttribute('src')) continue;
                                const text = sc.textContent || '';
                                if (text.length <= 500 || text.indexOf('{') === -1) continue;

                                let hitsSample = false;
                                for (let j = 0; j < sampleKeys.length; j++) {
                                    if (text.indexOf(sampleKeys[j]) !== -1) {
                                        hitsSample = true;
                                        break;
                                    }
                                }
                                if (!hitsSample) continue;

                                let root = null;
                                const trimmed = text.trim();
                                if (trimmed.charAt(0) === '{' || trimmed.charAt(0) === '[') {
                                    try { root = JSON.parse(trimmed); } catch (_) {}
                                }
                                if (!root) {
                                    const eqIdx = text.indexOf('=');
                                    if (eqIdx !== -1) {
                                        const braceIdx = text.indexOf('{', eqIdx);
                                        if (braceIdx !== -1) {
                                            const slice = extractBalancedJsonObject(text, braceIdx);
                                            if (slice) {
                                                try { root = JSON.parse(slice); } catch (_) {}
                                            }
                                        }
                                    }
                                }
                                if (!root || typeof root !== 'object') continue;

                                const stack = [root];
                                const seen = new Set();
                                while (stack.length > 0 && skeletonMap.size > 0) {
                                    const cur = stack.pop();
                                    if (!cur || typeof cur !== 'object' || seen.has(cur)) continue;
                                    seen.add(cur);
                                    if (Array.isArray(cur)) {
                                        for (let i = 0; i < cur.length; i++) {
                                            const el = cur[i];
                                            if (el && typeof el === 'object') stack.push(el);
                                        }
                                        continue;
                                    }

                                    const keys = Object.keys(cur);
                                    let matchedKey = null;
                                    for (let i = 0; i < keys.length; i++) {
                                        const val = cur[keys[i]];
                                        if (typeof val === 'string' && val.length > 1) {
                                            if (skeletonMap.has(val)) {
                                                matchedKey = val;
                                                break;
                                            }
                                            if (val.charAt(0) === '/' || /^https?:\/\//i.test(val)) {
                                                const pk = normalizeLinkKey(val);
                                                if (pk && skeletonMap.has(pk)) {
                                                    matchedKey = pk;
                                                    break;
                                                }
                                            }
                                        }
                                    }

                                    if (matchedKey) {
                                        let bestImg = '';
                                        let bestScore = 0;
                                        for (let i = 0; i < keys.length; i++) {
                                            const prop = keys[i];
                                            const val = cur[prop];
                                            if (typeof val !== 'string' || !/^https?:\/\//i.test(val)) continue;
                                            if (videoExtRe.test(val)) continue;
                                            let score = 0;
                                            if (highImgKeyRe.test(prop) && imgExtRe.test(val)) score = 4;
                                            else if (highImgKeyRe.test(prop)) score = 3;
                                            else if (midImgKeyRe.test(prop) && imgExtRe.test(val)) score = 2;
                                            else if (imgExtRe.test(val) || midImgKeyRe.test(prop)) score = 1;
                                            if (score > bestScore) {
                                                bestScore = score;
                                                bestImg = val;
                                            }
                                        }
                                        let title = '';
                                        const titleKeys = ['title', 'name', 'heading', 'label'];
                                        for (let i = 0; i < titleKeys.length; i++) {
                                            const tv = cur[titleKeys[i]];
                                            if (typeof tv === 'string') {
                                                const t = tv.trim();
                                                if (t && !/^https?:\/\//i.test(t)) {
                                                    title = t;
                                                    break;
                                                }
                                            }
                                        }
                                        if (bestImg && title) {
                                            const matchedAnchors = skeletonMap.get(matchedKey) || [];
                                            for (let i = 0; i < matchedAnchors.length; i++) {
                                                const anchor = matchedAnchors[i];
                                                if (!anchor.querySelector('img')) {
                                                    const imgEl = doc.createElement('img');
                                                    imgEl.setAttribute('src', bestImg);
                                                    imgEl.setAttribute('alt', title);
                                                    anchor.appendChild(imgEl);
                                                }
                                                if (!anchor.getAttribute('title')) {
                                                    anchor.setAttribute('title', title);
                                                }
                                            }
                                            skeletonMap.delete(matchedKey);
                                        }
                                    }

                                    for (let i = 0; i < keys.length; i++) {
                                        const child = cur[keys[i]];
                                        if (child && typeof child === 'object') stack.push(child);
                                    }
                                }
                            }
                        }

                        const safeHtml = normalizeHtmlForDomParser(html || '');
                        const parser = new DOMParser();
                        const doc = parser.parseFromString(safeHtml, 'text/html');
                        try { hydrateSkeletonLinksFromEmbeddedJson(doc); } catch (_) {}

                        const selectorFn = function(selector, context) {
                            if (typeof selector === 'string') {
                                if (selector.trim().startsWith('<')) {
                                    const tempDiv = doc.createElement('div');
                                    tempDiv.innerHTML = selector;
                                    return wrapElements(Array.from(tempDiv.childNodes), doc);
                                }

                                let elements;
                                if (context) {
                                    let contextList = [];
                                    if (typeof context === 'string') {
                                        const tempDiv = doc.createElement('div');
                                        tempDiv.innerHTML = context;
                                        contextList = [tempDiv];
                                    } else if (Array.isArray(context)) {
                                        contextList = context.map(c => c && (c._el || c)).filter(Boolean);
                                    } else if (context.jquery || context.length !== undefined) {
                                        for (let i = 0; i < context.length; i++) {
                                            const item = context[i];
                                            const raw = item && (item._el || item);
                                            if (raw) contextList.push(raw);
                                        }
                                    } else if (context._el) {
                                        contextList = [context._el];
                                    } else {
                                        contextList = [context];
                                    }
                                    elements = [];
                                    const seen = new Set();
                                    contextList.forEach(rawContext => {
                                        safeQuery(rawContext, selector).forEach(hit => {
                                            if (!seen.has(hit)) {
                                                seen.add(hit);
                                                elements.push(hit);
                                            }
                                        });
                                    });
                                    if (contextList.length > 1) sortInDocumentOrder(elements);
                                } else {
                                    elements = safeQuery(doc, selector);
                                }
                                return wrapElements(elements, doc);
                            }
                            if (selector instanceof Node || selector instanceof Element) {
                                return wrapElements([selector], doc);
                            }
                            if (selector && selector._el) {
                                return wrapElements([selector._el], doc);
                            }
                            if (Array.isArray(selector)) {
                                return wrapElements(selector.map(s => s && (s._el || s)).filter(Boolean), doc);
                            }
                            if (selector && selector.length !== undefined && selector.toArray) {
                                return selector;
                            }
                            return wrapElements([], doc);
                        };

                        selectorFn.html = function(target) {
                            if (target) {
                                const el = target._el || (target[0] && (target[0]._el || target[0])) || target;
                                if (el && el.outerHTML !== undefined) return el.outerHTML;
                            }
                            return doc.documentElement.innerHTML;
                        };
                        selectorFn.text = function(target) {
                            if (target) {
                                return selectorFn(target).text();
                            }
                            return (doc.body ? doc.body.textContent : doc.documentElement.textContent) || '';
                        };
                        selectorFn.root = function() {
                            return wrapElements([doc.documentElement], doc);
                        };

                        return selectorFn;
                    }
                },
                commonHeaders: {
                    "sec-ch-ua": '"Not_A Brand";v="8", "Chromium";v="124", "Google Chrome";v="124"',
                    "sec-ch-ua-mobile": "$secChUaMobile",
                    "sec-ch-ua-platform": $secChUaPlatform,
                    "User-Agent": $quotedUa,
                    "Accept-Language": "en-US,en;q=0.9"
                }
            };

            function createMockNode(el) {
                if (!el) return null;
                if (el._mockNode) return el._mockNode;

                const type = el.nodeType === 1 ? 'tag' : (el.nodeType === 3 ? 'text' : 'comment');
                const mockNode = {
                    _el: el,
                    type: type,
                    attribs: {},
                    get children() {
                        return Array.from(el.childNodes).map(child => createMockNode(child)).filter(Boolean);
                    },
                    get parent() {
                        return createMockNode(el.parentNode);
                    },
                    get prev() {
                        return createMockNode(el.previousSibling);
                    },
                    get next() {
                        return createMockNode(el.nextSibling);
                    }
                };

                if (type === 'tag') {
                    mockNode.name = el.localName || (el.tagName ? el.tagName.toLowerCase() : '') || '';
                    mockNode.tagName = mockNode.name;
                } else {
                    mockNode.data = el.nodeValue || el.textContent || '';
                }

                if (el.attributes) {
                    for (const attr of el.attributes) {
                        mockNode.attribs[attr.name] = attr.value;
                    }
                }

                el._mockNode = mockNode;
                return mockNode;
            }

            function wrapElements(elements, doc, prevObject) {
                const wrapped = {
                    length: elements.length,
                    prevObject: prevObject || null,
                    end: function() {
                        return this.prevObject || wrapElements([], doc);
                    },
                    [Symbol.iterator]: function*() {
                        for (let i = 0; i < this.length; i++) {
                            yield this[i];
                        }
                    },
                    text: function() {
                        if (elements.length === 0) return "";
                        return Array.from(elements).map(el => el.textContent).join(" ").trim();
                    },
                    attr: function(name, value) {
                        if (arguments.length === 0) {
                            if (elements.length === 0) return undefined;
                            const all = {};
                            const el = elements[0];
                            if (el && el.nodeType === 1 && el.attributes) {
                                for (const attr of el.attributes) {
                                    all[attr.name] = attr.value;
                                }
                            }
                            return all;
                        }
                        if (elements.length === 0) return value !== undefined ? this : undefined;
                        if (!name) return undefined;
                        if (value !== undefined) {
                            elements.forEach(el => {
                                if (el && el.nodeType === 1 && el.setAttribute) {
                                    el.setAttribute(name, value);
                                }
                            });
                            return this;
                        }
                        const firstEl = elements[0];
                        return (firstEl && firstEl.nodeType === 1 && firstEl.hasAttribute && firstEl.hasAttribute(name))
                            ? firstEl.getAttribute(name)
                            : undefined;
                    },
                    prop: function(name, value) {
                        if (elements.length === 0) return value !== undefined ? this : undefined;
                        const el = elements[0];
                        if (value !== undefined) {
                            el[name] = value;
                            return this;
                        }
                        if (name === 'tagName' || name === 'nodeName') return el.tagName;
                        if (name in el) return el[name];
                        return this.attr(name);
                    },
                    find: function(selector) {
                        const found = [];
                        const seen = new Set();
                        const pushUnique = function(subEl) {
                            if (subEl && !seen.has(subEl)) {
                                seen.add(subEl);
                                found.push(subEl);
                            }
                        };
                        if (typeof selector === 'string') {
                            elements.forEach(el => {
                                safeQuery(el, selector).forEach(pushUnique);
                            });
                            if (elements.length > 1) sortInDocumentOrder(found);
                        } else if (selector) {
                            const targets = [];
                            if (selector instanceof Node || selector instanceof Element) {
                                targets.push(selector);
                            } else if (selector._el) {
                                targets.push(selector._el);
                            } else if (typeof selector.length === 'number') {
                                for (let i = 0; i < selector.length; i++) {
                                    const t = selector[i] && (selector[i]._el || selector[i]);
                                    if (t) targets.push(t);
                                }
                            }
                            targets.forEach(t => {
                                if (elements.some(el => el !== t && el.contains && el.contains(t))) {
                                    pushUnique(t);
                                }
                            });
                        }
                        return wrapElements(found, doc, this);
                    },
                    next: function(selector) {
                        const nextEls = [];
                        const seen = new Set();
                        elements.forEach(el => {
                            const next = el.nextElementSibling;
                            if (next && !seen.has(next) && (!selector || safeMatches(next, selector, doc))) {
                                seen.add(next);
                                nextEls.push(next);
                            }
                        });
                        return wrapElements(nextEls, doc, this);
                    },
                    prev: function(selector) {
                        const prevEls = [];
                        const seen = new Set();
                        elements.forEach(el => {
                            const prev = el.previousElementSibling;
                            if (prev && !seen.has(prev) && (!selector || safeMatches(prev, selector, doc))) {
                                seen.add(prev);
                                prevEls.push(prev);
                            }
                        });
                        return wrapElements(prevEls, doc, this);
                    },
                    nextUntil: function(selector, filterSelector) {
                        const els = [];
                        const seen = new Set();
                        const stopSet = new Set();
                        if (selector && typeof selector !== 'string') {
                            if (selector._el) stopSet.add(selector._el);
                            else if (selector.nodeType) stopSet.add(selector);
                            else if (typeof selector.length === 'number') {
                                for (let i = 0; i < selector.length; i++) {
                                    const raw = selector[i] && (selector[i]._el || selector[i]);
                                    if (raw) stopSet.add(raw);
                                }
                            }
                        }
                        elements.forEach(el => {
                            let next = el.nextElementSibling;
                            while (next) {
                                if (typeof selector === 'string' && safeMatches(next, selector, doc)) break;
                                if (stopSet.size > 0 && stopSet.has(next)) break;
                                if ((!filterSelector || safeMatches(next, filterSelector, doc)) && !seen.has(next)) {
                                    seen.add(next);
                                    els.push(next);
                                }
                                next = next.nextElementSibling;
                            }
                        });
                        return wrapElements(els, doc, this);
                    },
                    prevUntil: function(selector, filterSelector) {
                        const els = [];
                        const seen = new Set();
                        const stopSet = new Set();
                        if (selector && typeof selector !== 'string') {
                            if (selector._el) stopSet.add(selector._el);
                            else if (selector.nodeType) stopSet.add(selector);
                            else if (typeof selector.length === 'number') {
                                for (let i = 0; i < selector.length; i++) {
                                    const raw = selector[i] && (selector[i]._el || selector[i]);
                                    if (raw) stopSet.add(raw);
                                }
                            }
                        }
                        elements.forEach(el => {
                            let prev = el.previousElementSibling;
                            while (prev) {
                                if (typeof selector === 'string' && safeMatches(prev, selector, doc)) break;
                                if (stopSet.size > 0 && stopSet.has(prev)) break;
                                if ((!filterSelector || safeMatches(prev, filterSelector, doc)) && !seen.has(prev)) {
                                    seen.add(prev);
                                    els.push(prev);
                                }
                                prev = prev.previousElementSibling;
                            }
                        });
                        return wrapElements(els, doc, this);
                    },
                    parentsUntil: function(selector, filterSelector) {
                        const els = [];
                        const seen = new Set();
                        elements.forEach(el => {
                            let par = el.parentElement;
                            while (par) {
                                if (typeof selector === 'string' && safeMatches(par, selector, doc)) break;
                                if ((!filterSelector || safeMatches(par, filterSelector, doc)) && !seen.has(par)) {
                                    seen.add(par);
                                    els.push(par);
                                }
                                par = par.parentElement;
                            }
                        });
                        return wrapElements(els, doc, this);
                    },
                    nextAll: function(selector) {
                        const nextEls = [];
                        elements.forEach(el => {
                            let next = el.nextElementSibling;
                            while (next) {
                                if (!selector || safeMatches(next, selector, doc)) {
                                    nextEls.push(next);
                                }
                                next = next.nextElementSibling;
                            }
                        });
                        return wrapElements(Array.from(new Set(nextEls)), doc, this);
                    },
                    prevAll: function(selector) {
                        const prevEls = [];
                        elements.forEach(el => {
                            let prev = el.previousElementSibling;
                            while (prev) {
                                if (!selector || safeMatches(prev, selector, doc)) {
                                    prevEls.push(prev);
                                }
                                prev = prev.previousElementSibling;
                            }
                        });
                        return wrapElements(Array.from(new Set(prevEls)), doc, this);
                    },
                    parents: function(selector) {
                        const parentsEls = [];
                        elements.forEach(el => {
                            let par = el.parentElement;
                            while (par) {
                                if (!selector || safeMatches(par, selector, doc)) {
                                    parentsEls.push(par);
                                }
                                par = par.parentElement;
                            }
                        });
                        return wrapElements(Array.from(new Set(parentsEls)), doc, this);
                    },
                    clone: function() {
                        const cloned = elements.map(el => el.cloneNode(true));
                        return wrapElements(cloned, doc, this);
                    },
                    closest: function(selector) {
                        const closestEls = [];
                        elements.forEach(el => {
                            let cur = el;
                            while (cur) {
                                if (safeMatches(cur, selector, doc)) {
                                    closestEls.push(cur);
                                    break;
                                }
                                cur = cur.parentElement;
                            }
                        });
                        return wrapElements(Array.from(new Set(closestEls)), doc, this);
                    },
                    parent: function(selector) {
                        const parents = [];
                        elements.forEach(el => {
                            const par = el.parentElement;
                            if (par && (!selector || safeMatches(par, selector, doc))) {
                                parents.push(par);
                            }
                        });
                        return wrapElements(parents, doc, this);
                    },
                    children: function(selector) {
                        const childEls = [];
                        elements.forEach(el => {
                            if (el.children) {
                                Array.from(el.children).forEach(child => {
                                    if (!selector || safeMatches(child, selector, doc)) {
                                        childEls.push(child);
                                    }
                                });
                            }
                        });
                        return wrapElements(childEls, doc, this);
                    },
                    first: function() {
                        return wrapElements(elements.length > 0 ? [elements[0]] : [], doc, this);
                    },
                    last: function() {
                        return wrapElements(elements.length > 0 ? [elements[elements.length - 1]] : [], doc, this);
                    },
                    eq: function(index) {
                        const idx = index < 0 ? elements.length + index : index;
                        return wrapElements(idx >= 0 && idx < elements.length ? [elements[idx]] : [], doc, this);
                    },
                    each: function(callback) {
                        elements.forEach((el, idx) => {
                            const mockNode = createMockNode(el);
                            callback.call(mockNode, idx, mockNode);
                        });
                        return this;
                    },
                    map: function(callback) {
                        const res = [];
                        Array.from(elements).forEach((el, idx) => {
                            const mockNode = createMockNode(el);
                            const out = callback.call(mockNode, idx, mockNode);
                            if (out === null || out === undefined) return;
                            if (Array.isArray(out)) {
                                out.forEach(item => {
                                    if (item !== null && item !== undefined) res.push(item);
                                });
                            } else {
                                res.push(out);
                            }
                        });
                        function wrapMapResult(arr) {
                            const nativeSlice = arr.slice;
                            arr.get = function(index) {
                                if (index === undefined) return arr;
                                return arr[index];
                            };
                            arr.toArray = function() { return arr; };
                            arr.slice = function(start, end) {
                                return wrapMapResult(nativeSlice.call(arr, start, end));
                            };
                            return arr;
                        }
                        return wrapMapResult(res);
                    },
                    filter: function(selector) {
                        if (typeof selector === 'string') {
                            return wrapElements(elements.filter(el => safeMatches(el, selector, doc)), doc, this);
                        } else if (typeof selector === 'function') {
                            return wrapElements(elements.filter((el, idx) => {
                                const mockNode = createMockNode(el);
                                return selector.call(mockNode, idx, mockNode);
                            }), doc, this);
                        }
                        return this;
                    },
                    has: function(selector) {
                        if (typeof selector === 'string') {
                            return wrapElements(elements.filter(el => safeQuery(el, selector).length > 0), doc, this);
                        }
                        const rawTarget = selector && (selector._el || (selector[0] && (selector[0]._el || selector[0])) || (selector.nodeType ? selector : null));
                        if (!rawTarget) return wrapElements([], doc, this);
                        return wrapElements(elements.filter(el => el !== rawTarget && el.contains && el.contains(rawTarget)), doc, this);
                    },
                    html: function() {
                        if (elements.length === 0) return "";
                        const first = elements[0];
                        return (first && first.innerHTML !== undefined) ? first.innerHTML : "";
                    },
                    val: function() {
                        if (elements.length === 0) return undefined;
                        return elements[0].value;
                    },
                    hasClass: function(className) {
                        return elements.some(el => el && el.nodeType === 1 && el.classList && el.classList.contains(className));
                    },
                    is: function(selector) {
                        return elements.some(el => safeMatches(el, selector, doc));
                    },
                    toArray: function() {
                        return Array.from(elements).map(el => wrapElements([el], doc, this));
                    },
                    get: function(index) {
                        if (index === undefined) {
                            return elements.map(el => createMockNode(el));
                        }
                        const idx = index < 0 ? elements.length + index : index;
                        return createMockNode(elements[idx]);
                    },
                    data: function(name, value) {
                        if (name === undefined) {
                            if (elements.length === 0) return {};
                            const dataObj = {};
                            const el = elements[0];
                            if (el.attributes) {
                                for (const attr of el.attributes) {
                                    if (attr.name.startsWith('data-')) {
                                        const key = attr.name.substring(5).replace(/-([a-z])/g, g => g[1].toUpperCase());
                                        dataObj[key] = attr.value;
                                    }
                                }
                            }
                            return dataObj;
                        }
                        if (value !== undefined) {
                            const attrName = 'data-' + name.replace(/([A-Z])/g, '-${'$'}1').toLowerCase();
                            elements.forEach(el => {
                                if (el.setAttribute) el.setAttribute(attrName, value);
                            });
                            return this;
                        }
                        const attrName = 'data-' + name.replace(/([A-Z])/g, '-${'$'}1').toLowerCase();
                        return this.attr(attrName);
                    },
                    contents: function() {
                        const allNodes = [];
                        elements.forEach(el => {
                            Array.from(el.childNodes).forEach(child => allNodes.push(child));
                        });
                        return wrapElements(allNodes, doc, this);
                    },
                    siblings: function(selector) {
                        const siblingEls = [];
                        elements.forEach(el => {
                            if (el.parentElement) {
                                Array.from(el.parentElement.children).forEach(sibling => {
                                    if (sibling !== el && (!selector || safeMatches(sibling, selector, doc))) {
                                        siblingEls.push(sibling);
                                    }
                                });
                            }
                        });
                        return wrapElements(siblingEls, doc, this);
                    },
                    addClass: function(className) {
                        elements.forEach(el => el.classList && el.classList.add(className));
                        return this;
                    },
                    removeClass: function(className) {
                        elements.forEach(el => el.classList && el.classList.remove(className));
                        return this;
                    },
                    remove: function() {
                        elements.forEach(el => el.parentNode && el.parentNode.removeChild(el));
                        return this;
                    },
                    empty: function() {
                        elements.forEach(el => {
                            while (el.firstChild) el.removeChild(el.firstChild);
                        });
                        return this;
                    },
                    replaceWith: function(content) {
                        elements.forEach(el => {
                            if (typeof content === 'string' && el.parentNode) {
                                const tempDiv = doc.createElement('div');
                                tempDiv.innerHTML = content;
                                while (tempDiv.firstChild) {
                                    el.parentNode.insertBefore(tempDiv.firstChild, el);
                                }
                                el.parentNode.removeChild(el);
                            }
                        });
                        return this;
                    },
                    not: function(selector) {
                        if (typeof selector === 'string') {
                            return wrapElements(elements.filter(el => !safeMatches(el, selector, doc)), doc, this);
                        }
                        if (typeof selector === 'function') {
                            return wrapElements(elements.filter((el, idx) => {
                                const mockNode = createMockNode(el);
                                return !selector.call(mockNode, idx, mockNode);
                            }), doc, this);
                        }
                        if (selector) {
                            const exclude = new Set();
                            if (selector._el) exclude.add(selector._el);
                            else if (selector.nodeType) exclude.add(selector);
                            else if (typeof selector.length === 'number') {
                                for (let i = 0; i < selector.length; i++) {
                                    const raw = selector[i] && (selector[i]._el || selector[i]);
                                    if (raw) exclude.add(raw);
                                }
                            }
                            return wrapElements(elements.filter(el => !exclude.has(el)), doc, this);
                        }
                        return this;
                    },
                    add: function(selector, context) {
                        const combined = elements.slice();
                        const seen = new Set(combined);
                        const pushEl = function(node) {
                            const raw = node && node._el ? node._el : node;
                            if (raw && !seen.has(raw)) {
                                seen.add(raw);
                                combined.push(raw);
                            }
                        };
                        if (typeof selector === 'string') {
                            if (selector.trim().startsWith('<')) {
                                const tempDiv = doc.createElement('div');
                                tempDiv.innerHTML = selector;
                                Array.from(tempDiv.childNodes).forEach(pushEl);
                            } else {
                                const root = context ? (context._el || (context[0] && (context[0]._el || context[0])) || doc) : doc;
                                safeQuery(root, selector).forEach(pushEl);
                            }
                        } else if (Array.isArray(selector)) {
                            selector.forEach(pushEl);
                        } else if (selector && typeof selector.length === 'number') {
                            for (let i = 0; i < selector.length; i++) pushEl(selector[i]);
                        } else if (selector) {
                            pushEl(selector);
                        }
                        return wrapElements(sortInDocumentOrder(combined), doc, this);
                    },
                    index: function() {
                        if (elements.length === 0) return -1;
                        const el = elements[0];
                        if (!el.parentElement) return -1;
                        return Array.from(el.parentElement.children).indexOf(el);
                    },
                    slice: function(start, end) {
                        return wrapElements(Array.from(elements).slice(start, end), doc, this);
                    }
                };

                wrapped.attribs = {};
                for (let i = 0; i < elements.length; i++) {
                    const el = elements[i];
                    if (el) {
                        const mockNode = createMockNode(el);
                        wrapped[i] = mockNode;
                        if (i === 0) {
                            wrapped.attribs = mockNode.attribs;
                        }
                    }
                }
                return wrapped;
            }
        """.trimIndent()
    }
}
