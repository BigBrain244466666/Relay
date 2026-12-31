import bundledFFmpeg from "ffmpeg-static";
const ffmpeg = process.env.RELAY_FFMPEG || bundledFFmpeg;
import { spawn } from "child_process";
import { create as contentDisposition } from "content-disposition-header";

import { env } from "../config.js";
import { destroyInternalStream } from "./manage.js";
import { hlsExceptions } from "../processing/service-config.js";
import { closeResponse, pipe, estimateTunnelLength, estimateAudioMultiplier } from "./shared.js";

const metadataTags = new Set([
    "album",
    "composer",
    "genre",
    "copyright",
    "title",
    "artist",
    "album_artist",
    "track",
    "date",
    "sublanguage"
]);

const convertMetadataToFFmpeg = (metadata) => {
    const args = [];

    for (const [ name, value ] of Object.entries(metadata)) {
        if (metadataTags.has(name)) {
            if (name === "sublanguage") {
                args.push('-metadata:s:s:0', `language=${value}`);
                continue;
            }
            args.push('-metadata', `${name}=${value.replace(/[\u0000-\u0009]/g, '')}`); // skipcq: JS-0004
        } else {
            throw `${name} metadata tag is not supported.`;
        }
    }

    return args;
}

const killProcess = (p) => {
    p?.kill('SIGTERM'); // ask the process to terminate itself gracefully

    setTimeout(() => {
        if (p?.exitCode === null)
            p?.kill('SIGKILL'); // brutally murder the process if it didn't quit
    }, 5000);
}

const getCommand = (args) => {
    if (process.platform !== 'win32' && typeof env.processingPriority === 'number' && !isNaN(env.processingPriority)) {
        return ['nice', ['-n', env.processingPriority.toString(), ffmpeg, ...args]]
    }
    return [ffmpeg, args]
}

const render = async (res, streamInfo, ffargs, estimateMultiplier) => {
    let child;
    let cleaned = false;
    const urls = Array.isArray(streamInfo.urls) ? streamInfo.urls : [streamInfo.urls];
    const cleanup = () => {
        if (cleaned) return;
        cleaned = true;
        if (child && child.exitCode === null) killProcess(child);
        urls.map(destroyInternalStream);
    };
    const fail = () => {
        if (!res.headersSent) res.sendStatus(502);
        else if (!res.writableEnded) res.destroy();
        cleanup();
    };
    try {
        // Standard output is portable across Windows and POSIX FFmpeg builds.
        // Never log signed upstream URLs or tunnel query parameters.
        child = spawn(...getCommand(['-nostdin', '-hide_banner', '-loglevel', 'error', ...ffargs]), {
            windowsHide: true,
            stdio: ['ignore', 'pipe', 'pipe'],
        });
        let diagnostic = '';
        child.stderr.on('data', chunk => {
            diagnostic = (diagnostic + chunk.toString()).slice(-4096);
        });
        child.on('error', error => {
            console.error('[Relay Cobalt] FFmpeg spawn failed:', error.code || 'unknown');
            fail();
        });
        res.setHeader('Content-Disposition', contentDisposition(streamInfo.filename));
        if (streamInfo.audioFormat === 'mp3') res.setHeader('Content-Type', 'audio/mpeg');
        let bytes = 0;
        child.stdout.on('data', chunk => { bytes += chunk.length; });
        child.stdout.on('error', fail);
        // Wait for the child exit status before finalizing the HTTP response.
        child.stdout.pipe(res, { end: false });
        child.on('close', (code, signal) => {
            if (cleaned) return;
            if (code !== 0 || bytes === 0) {
                const safe = diagnostic.replace(/https?:\/\/[^\s'"<>]+/gi, '[URL redacted]');
                console.error('[Relay Cobalt] FFmpeg failed:', 'exit=' + code, 'signal=' + signal, 'bytes=' + bytes, safe);
                fail();
            } else {
                console.log('[Relay Cobalt] FFmpeg completed:', bytes, 'bytes');
                res.end();
                cleanup();
            }
        });
        res.on('close', cleanup);
        res.on('error', cleanup);
    } catch (error) {
        console.error('[Relay Cobalt] Conversion setup failed:', error?.code || error?.name || 'unknown');
        fail();
    }
}

const remux = async (streamInfo, res) => {
    const format = streamInfo.filename.split('.').pop();
    const urls = Array.isArray(streamInfo.urls) ? streamInfo.urls : [streamInfo.urls];
    const args = urls.flatMap(url => ['-i', url]);

    // if the stream type is merge, we expect two URLs
    if (streamInfo.type === 'merge' && urls.length !== 2) {
        return closeResponse(res);
    }

    if (streamInfo.subtitles) {
        args.push(
            '-i', streamInfo.subtitles,
            '-map', `${urls.length}:s`,
            '-c:s', format === 'mp4' ? 'mov_text' : 'webvtt',
        );
    }

    if (urls.length === 2) {
        args.push(
            '-map', '0:v',
            '-map', '1:a',
        );
    } else {
        args.push(
            '-map', '0:v:0',
            '-map', '0:a:0'
        );
    }

    args.push(
        '-c:v', 'copy',
        ...(streamInfo.type === 'mute' ? ['-an'] : ['-c:a', 'copy'])
    );

    if (format === 'mp4') {
        args.push('-movflags', 'faststart+frag_keyframe+empty_moov');
    }

    if (streamInfo.type !== 'mute' && streamInfo.isHLS && hlsExceptions.has(streamInfo.service)) {
        if (streamInfo.service === 'youtube' && format === 'webm') {
            args.push('-c:a', 'libopus');
        } else {
            args.push('-c:a', 'aac', '-bsf:a', 'aac_adtstoasc');
        }
    }

    if (streamInfo.metadata) {
        args.push(...convertMetadataToFFmpeg(streamInfo.metadata));
    }

    args.push('-f', format === 'mkv' ? 'matroska' : format, 'pipe:1');

    await render(res, streamInfo, args);
}

const convertAudio = async (streamInfo, res) => {
    const args = [
        '-i', streamInfo.urls,
        '-vn',
        ...(streamInfo.audioCopy ? ['-c:a', 'copy'] : ['-b:a', `${streamInfo.audioBitrate}k`]),
    ];

    if (streamInfo.audioFormat === 'mp3' && streamInfo.audioBitrate === '8') {
        args.push('-ar', '12000');
    }

    if (streamInfo.audioFormat === 'opus') {
        args.push('-vbr', 'off');
    }

    if (streamInfo.audioFormat === 'mp4a') {
        args.push('-movflags', 'frag_keyframe+empty_moov');
    }

    if (streamInfo.metadata) {
        args.push(...convertMetadataToFFmpeg(streamInfo.metadata));
    }

    args.push(
        '-f',
        streamInfo.audioFormat === 'm4a' ? 'ipod' : streamInfo.audioFormat,
        'pipe:1',
    );

    await render(
        res,
        streamInfo,
        args,
        estimateAudioMultiplier(streamInfo) * 1.1,
    );
}

const convertGif = async (streamInfo, res) => {
    const args = [
        '-i', streamInfo.urls,

        '-vf',
        'scale=-1:-1:flags=lanczos,split[s0][s1];[s0]palettegen[p];[s1][p]paletteuse',
        '-loop', '0',

        '-f', 'gif', 'pipe:1',
    ];

    await render(
        res,
        streamInfo,
        args,
        60,
    );
}

export default {
    remux,
    convertAudio,
    convertGif,
}
