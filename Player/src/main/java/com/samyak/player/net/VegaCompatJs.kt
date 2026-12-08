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
                    filteredElements.forEach(el => {
                        let rightElements = [];
                        if (firstChar === '>') {
                            rightElements = Array.from(el.children || []).filter(ch => safeMatches(ch, subSelector, root.ownerDocument || root));
                        } else if (firstChar === '+') {
                            const nxt = el.nextElementSibling;
                            if (nxt && safeMatches(nxt, subSelector, root.ownerDocument || root)) {
                                rightElements = [nxt];
                            }
                        } else if (firstChar === '~') {
                            let nxt = el.nextElementSibling;
                            while (nxt) {
                                if (safeMatches(nxt, subSelector, root.ownerDocument || root)) {
                                    rightElements.push(nxt);
                                }
                                nxt = nxt.nextElementSibling;
                            }
                        } else {
                            rightElements = safeQuery(el, rightPart);
                        }
                        rightElements.forEach(rel => {
                            if (!seen.has(rel)) {
                                seen.add(rel);
                                finalResults.push(rel);
                            }
                        });
                    });
                    return finalResults;
                }
                if (rightPart.includes(':not(') || rightPart.includes(':contains(') || /:(first|last|eq\(\d+\)|odd|even)/.test(rightPart)) {
                    const allCandidates = safeQuery(root, '*' + rightPart);
                    const allowed = new Set(allCandidates);
                    return filteredElements.filter(el => allowed.has(el));
                }
                return filteredElements.filter(el => safeMatches(el, rightPart, root.ownerDocument || root));
            }

            function safeQuery(root, selector) {
                if (!selector || !root) return [];
                const parts = splitByComma(selector);
                if (parts.length > 1) {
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
                    return results;
                }

                selector = selector.trim();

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

                const eqMatch = selector.match(/^(.*?):(first|last|eq\((\d+)\)|odd|even)(.*)$/);
                if (eqMatch) {
                    const baseSel = eqMatch[1].trim() || "*";
                    const pseudo = eqMatch[2];
                    const eqIdx = eqMatch[3] !== undefined ? parseInt(eqMatch[3], 10) : -1;
                    const rawRight = eqMatch[4] || "";
                    const baseEls = safeQuery(root, baseSel);
                    let picked = [];
                    if (pseudo === 'first') {
                        if (baseEls.length > 0) picked = [baseEls[0]];
                    } else if (pseudo === 'last') {
                        if (baseEls.length > 0) picked = [baseEls[baseEls.length - 1]];
                    } else if (pseudo === 'odd') {
                        picked = baseEls.filter((_, i) => i % 2 === 1);
                    } else if (pseudo === 'even') {
                        picked = baseEls.filter((_, i) => i % 2 === 0);
                    } else if (eqIdx >= 0 && eqIdx < baseEls.length) {
                        picked = [baseEls[eqIdx]];
                    }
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
                    if (!selector.includes(':contains') && !/:(first|last|eq\(|odd|even)/.test(selector)) {
                        return el.matches(selector);
                    }
                    const simpleContainsRegex = /^([^:\s]+):contains\((['"]?)(.*?)\2\)${'$'}/;
                    const match = selector.trim().match(simpleContainsRegex);
                    if (match) {
                        const baseSelector = match[1];
                        const text = match[3];
                        return el.matches(baseSelector) && (el.textContent || "").includes(text);
                    }
                    const allMatched = safeQuery(doc || el.ownerDocument || document, selector);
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
                    console.error("Error executing " + providerValue + "/" + moduleName + ":", e);
                }
                if (!window.vegaModules) window.vegaModules = {};
                if (!window.vegaModules[providerValue]) window.vegaModules[providerValue] = {};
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
            window.__vegaHttpFetch = function(url, method, headersJson, bodyData) {
                if (window.AndroidBridge && typeof window.AndroidBridge.httpFetchAsync === 'function') {
                    return new Promise(function(resolve, reject) {
                        const reqId = 'hf_' + (++window.__vegaHttpReqCounter);
                        window.__vegaHttpPending[reqId] = { resolve: resolve, reject: reject };
                        try {
                            window.AndroidBridge.httpFetchAsync(reqId, url, method, headersJson, bodyData);
                        } catch (err) {
                            delete window.__vegaHttpPending[reqId];
                            reject(err);
                        }
                    });
                }
                return Promise.resolve(window.AndroidBridge.httpFetch(url, method, headersJson, bodyData));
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
                        const safeHtml = html || '';
                        const parser = new DOMParser();
                        const doc = parser.parseFromString(safeHtml, 'text/html');

                        const selectorFn = function(selector, context) {
                            if (typeof selector === 'string') {
                                if (selector.trim().startsWith('<')) {
                                    const tempDiv = doc.createElement('div');
                                    tempDiv.innerHTML = selector;
                                    return wrapElements(Array.from(tempDiv.childNodes), doc);
                                }

                                let elements;
                                if (context) {
                                    let rawContext;
                                    if (typeof context === 'string') {
                                        const tempDiv = doc.createElement('div');
                                        tempDiv.innerHTML = context;
                                        rawContext = tempDiv;
                                    } else if (context.jquery || context.length !== undefined) {
                                        rawContext = context[0] ? (context[0]._el || context[0]) : null;
                                    } else if (context._el) {
                                        rawContext = context._el;
                                    } else {
                                        rawContext = context;
                                    }
                                    elements = rawContext ? safeQuery(rawContext, selector) : [];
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
                            if (el && el.attributes) {
                                for (const attr of el.attributes) {
                                    all[attr.name] = attr.value;
                                }
                            }
                            return all;
                        }
                        if (elements.length === 0) return value !== undefined ? this : undefined;
                        if (!name) return undefined;
                        if (value !== undefined) {
                            elements.forEach(el => el.setAttribute(name, value));
                            return this;
                        }
                        return elements[0].hasAttribute(name) ? elements[0].getAttribute(name) : undefined;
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
                        elements.forEach(el => {
                            safeQuery(el, selector).forEach(subEl => {
                                found.push(subEl);
                            });
                        });
                        return wrapElements(found, doc, this);
                    },
                    next: function(selector) {
                        const nextEls = [];
                        elements.forEach(el => {
                            const next = el.nextElementSibling;
                            if (next && (!selector || safeMatches(next, selector, doc))) {
                                nextEls.push(next);
                            }
                        });
                        return wrapElements(nextEls, doc, this);
                    },
                    prev: function(selector) {
                        const prevEls = [];
                        elements.forEach(el => {
                            const prev = el.previousElementSibling;
                            if (prev && (!selector || safeMatches(prev, selector, doc))) {
                                prevEls.push(prev);
                            }
                        });
                        return wrapElements(prevEls, doc, this);
                    },
                    nextUntil: function(selector) {
                        const els = [];
                        elements.forEach(el => {
                            let next = el.nextElementSibling;
                            while (next) {
                                if (selector && safeMatches(next, selector, doc)) break;
                                els.push(next);
                                next = next.nextElementSibling;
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
                        const res = Array.from(elements).map((el, idx) => {
                            const mockNode = createMockNode(el);
                            return callback.call(mockNode, idx, mockNode);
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
                    html: function() {
                        if (elements.length === 0) return "";
                        return elements[0].innerHTML;
                    },
                    val: function() {
                        if (elements.length === 0) return undefined;
                        return elements[0].value;
                    },
                    hasClass: function(className) {
                        return elements.some(el => el.classList && el.classList.contains(className));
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
                        return wrapElements(combined, doc, this);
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
