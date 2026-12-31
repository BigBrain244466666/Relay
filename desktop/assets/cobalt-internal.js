import { request } from "undici";
import { Readable } from "node:stream";
import { closeRequest, getHeaders, pipe } from "./shared.js";
import { handleHlsPlaylist, isHlsResponse, probeInternalHLSTunnel } from "./internal-hls.js";

const CHUNK_SIZE = BigInt(8e6); // 8 MB

// Relay diagnostics: never log upstream URLs, headers containing credentials, or response bodies.
const log = (phase, status, type, length) => console.log('[Relay Cobalt] upstream', phase,
    'status=' + (status ?? 'unknown'), 'type=' + (String(type || 'missing').split(';')[0].replace(/[^a-zA-Z0-9/_.+-]/g, '').slice(0, 80)),
    'length=' + (/^\d+$/.test(String(length)) ? length : 'unknown'));
const failureStatus = status => [401, 403, 404, 429, 451].includes(status) ? status : 502;
const abortResponse = (res, controller, status = 502) => {
    if (!res.headersSent) {
        res.removeHeader('Content-Length');
        res.removeHeader('Content-Type');
        res.status(failureStatus(status)).end();
    } else if (!res.writableEnded) res.destroy();
    closeRequest(controller);
};
const safeError = error => String(error?.code || error?.name || 'unknown').replace(/[^a-zA-Z0-9_.-]/g, '').slice(0, 80);

const serviceNeedsChunks = new Set(["youtube", "vk"]);

async function* readChunks(streamInfo, size) {
    let read = 0n;
    while (read < size) {
        if (streamInfo.controller.signal.aborted) {
            throw new Error("controller aborted");
        }

        const chunk = await request(streamInfo.url, {
            headers: {
                ...getHeaders(streamInfo.service),
                Range: `bytes=${read}-${read + CHUNK_SIZE}`
            },
            dispatcher: streamInfo.dispatcher,
            signal: streamInfo.controller.signal,
            maxRedirections: 4
        });

        if (read === 0n || chunk.statusCode !== 206) log('GET', chunk.statusCode, chunk.headers['content-type'], chunk.headers['content-length']);
        // Do not feed an HTTP error document to FFmpeg or retry an access refusal.
        const length = String(chunk.headers['content-length'] ?? '');
        if (![200, 206].includes(chunk.statusCode) || !/^\d+$/.test(length) || /^(text\/html|application\/json|text\/plain)(;|$)/i.test(chunk.headers['content-type'] || '')) {
            chunk.body.destroy();
            throw Object.assign(new Error('upstream audio request failed'), { status: chunk.statusCode });
        }
        const received = BigInt(length);
        if (!received || (chunk.statusCode === 200 && (read !== 0n || received !== size))) {
            chunk.body.destroy();
            throw new Error('invalid upstream audio length');
        }

        for await (const data of chunk.body) {
            yield data;
        }

        read += received;
    }
}

async function handleChunkedStream(streamInfo, res) {
    const { signal } = streamInfo.controller;

    try {
        const req = await fetch(streamInfo.url, {
            headers: getHeaders(streamInfo.service),
            method: 'HEAD',
            dispatcher: streamInfo.dispatcher,
            signal
        });
        streamInfo.url = req.url;
        const length = req.headers.get('content-length');
        log('HEAD', req.status, req.headers.get('content-type'), length);
        if (req.status !== 200 || !/^\d+$/.test(length ?? '') || BigInt(length) === 0n) {
            return abortResponse(res, streamInfo.controller, req.status);
        }
        const type = req.headers.get('content-type') || '';
        if (/^(text\/html|application\/json|text\/plain)(;|$)/i.test(type)) {
            console.error('[Relay Cobalt] upstream returned a non-media content type');
            return abortResponse(res, streamInfo.controller);
        }
        const size = BigInt(length);

        const generator = readChunks(streamInfo, size);

        const abortGenerator = () => {
            generator.return().catch(() => {});
            signal.removeEventListener('abort', abortGenerator);
        }

        signal.addEventListener('abort', abortGenerator);

        const stream = Readable.from(generator);

        for (const headerName of ['content-type', 'content-length']) {
            const headerValue = req.headers.get(headerName);
            if (headerValue) res.setHeader(headerName, headerValue);
        }

        stream.on('error', error => {
            console.error('[Relay Cobalt] upstream chunk failed:', safeError(error), 'status=' + (error.status ?? 'unknown'));
            abortResponse(res, streamInfo.controller, error.status);
        });
        res.on('close', () => closeRequest(streamInfo.controller));
        stream.pipe(res);
    } catch (error) {
        console.error('[Relay Cobalt] upstream HEAD failed:', safeError(error));
        abortResponse(res, streamInfo.controller);
    }
}

async function handleGenericStream(streamInfo, res) {
    const { signal } = streamInfo.controller;
    const cleanup = () => res.end();

    try {
        const fileResponse = await request(streamInfo.url, {
            headers: {
                ...Object.fromEntries(streamInfo.headers),
                host: undefined
            },
            dispatcher: streamInfo.dispatcher,
            signal,
            maxRedirections: 16
        });

        log('GET generic', fileResponse.statusCode, fileResponse.headers['content-type'], fileResponse.headers['content-length']);
        res.status(fileResponse.statusCode);
        fileResponse.body.on('error', () => {});

        const isHls = isHlsResponse(fileResponse, streamInfo);

        for (const [ name, value ] of Object.entries(fileResponse.headers)) {
            if (!isHls || name.toLowerCase() !== 'content-length') {
                res.setHeader(name, value);
            }
        }

        if (fileResponse.statusCode < 200 || fileResponse.statusCode > 299) {
            fileResponse.body.destroy();
            return abortResponse(res, streamInfo.controller, fileResponse.statusCode);
        }

        if (isHls) {
            await handleHlsPlaylist(streamInfo, fileResponse, res);
        } else {
            pipe(fileResponse.body, res, cleanup);
        }
    } catch (error) {
        console.error('[Relay Cobalt] generic stream failed:', safeError(error));
        abortResponse(res, streamInfo.controller);
    }
}

export function internalStream(streamInfo, res) {
    if (streamInfo.headers) {
        streamInfo.headers.delete('icy-metadata');
    }

    if (serviceNeedsChunks.has(streamInfo.service) && !streamInfo.isHLS) {
        return handleChunkedStream(streamInfo, res);
    }

    return handleGenericStream(streamInfo, res);
}

export async function probeInternalTunnel(streamInfo) {
    try {
        const signal = AbortSignal.timeout(3000);
        const headers = {
            ...Object.fromEntries(streamInfo.headers || []),
            ...getHeaders(streamInfo.service),
            host: undefined,
            range: undefined
        };

        if (streamInfo.isHLS) {
            return probeInternalHLSTunnel({
                ...streamInfo,
                signal,
                headers
            });
        }

        const response = await request(streamInfo.url, {
            method: 'HEAD',
            headers,
            dispatcher: streamInfo.dispatcher,
            signal,
            maxRedirections: 16
        });

        if (response.statusCode !== 200)
            throw "status is not 200 OK";

        const size = +response.headers['content-length'];
        if (isNaN(size))
            throw "content-length is not a number";

        return size;
    } catch {}
}
