// Capability profile of the TV (server spec 5.9): the platform's <video> player. Starts from what
// the TV platform plays (same as the server's default profile) and drops every codec the device's
// decoders reject (`MediaSource.isTypeSupported`, which TVs answer from their hardware decoders).
// Containers cannot be probed; they follow the platform.

import { app } from '../app.svelte';
import { platform } from '../platform/index';
import { syncCapabilities, type CapabilityProfile } from '@kinovna/player';

type Video = CapabilityProfile['video'][number];

/** Probe types: codec → MSE MIME type (8-bit / 10-bit variants where they matter). */
const VIDEO_PROBES: Record<string, { base: string; tenBit?: string }> = {
	h264: { base: 'video/mp4; codecs="avc1.640033"' },
	hevc: { base: 'video/mp4; codecs="hvc1.1.6.L153.B0"', tenBit: 'video/mp4; codecs="hvc1.2.4.L153.B0"' },
	av1: { base: 'video/mp4; codecs="av01.0.12M.08"', tenBit: 'video/mp4; codecs="av01.0.12M.10"' },
	vp9: { base: 'video/webm; codecs="vp09.00.51.08"', tenBit: 'video/webm; codecs="vp09.02.51.10"' }
};

const AUDIO_PROBES: Record<string, string> = {
	aac: 'audio/mp4; codecs="mp4a.40.2"',
	mp3: 'audio/mpeg',
	ac3: 'audio/mp4; codecs="ac-3"',
	eac3: 'audio/mp4; codecs="ec-3"',
	opus: 'audio/webm; codecs="opus"',
	flac: 'audio/mp4; codecs="flac"',
	dts: 'audio/mp4; codecs="dtsc"'
};

function supported(type: string): boolean | null {
	const ms = globalThis.MediaSource;
	if (!ms || typeof ms.isTypeSupported !== 'function') return null;
	try {
		return ms.isTypeSupported(type);
	} catch {
		return null;
	}
}

const uhd = (codec: string, hdr: string[], dv_profiles: number[] = []): Video => ({
	codec,
	max_width: 3840,
	max_height: 2160,
	max_bit_depth: 10,
	hdr,
	dv_profiles
});

/** What the TV platform's player handles (LG webOS 5+ / Samsung Tizen 5+). */
function platformDefaults(): CapabilityProfile {
	const samsung = platform === 'tizen';
	// HDR10/HLG are a transfer function, not another bitstream: listed for every codec the
	// decoder plays (bit depth is checked separately)
	return {
		player: samsung ? 'tizen-video' : 'webos-video',
		delivery: { direct: true, hls: true },
		containers: samsung ? ['mkv', 'mp4', 'm4v', 'mov', 'ts', 'm2ts'] : ['mkv', 'mp4', 'm4v', 'mov', 'ts', 'm2ts', 'webm'],
		video: [
			uhd('hevc', samsung ? ['hdr10', 'hdr10plus', 'hlg'] : ['hdr10', 'hlg'], samsung ? [] : [5, 8]),
			{ ...uhd('h264', ['hdr10', 'hlg']), max_bit_depth: 8 },
			uhd('av1', ['hdr10', 'hlg']),
			uhd('vp9', ['hdr10', 'hlg']),
			// older codecs the TV players decode (refused needlessly otherwise)
			...['mpeg2video', 'mpeg4', 'vc1'].map((codec) => ({ ...uhd(codec, []), max_width: 1920, max_height: 1080, max_bit_depth: 8 }))
		],
		audio: [
			{ codec: 'aac', max_channels: 6 },
			{ codec: 'mp3', max_channels: 2 },
			{ codec: 'ac3', max_channels: 6 },
			{ codec: 'eac3', max_channels: 8 },
			// Samsung has no DTS/TrueHD (server spec ch. 10); LG models differ, the probe decides
			...(samsung ? [] : [{ codec: 'dts', max_channels: 6 }])
		],
		audio_passthrough: samsung ? [] : ['eac3', 'ac3'],
		// the <video> element does not draw subtitles: they arrive as WebVTT files
		subtitles: { render_text: ['webvtt'], render_image: [], embedded: false },
		max_bitrate: null
	};
}

/** Profile of this TV: platform defaults without the codecs the decoders reject. */
export function tvProfile(): CapabilityProfile {
	const profile = platformDefaults();
	profile.video = profile.video.flatMap((entry) => {
		const probe = VIDEO_PROBES[entry.codec];
		if (!probe) return [entry];
		if (supported(probe.base) === false) return [];
		if (probe.tenBit && supported(probe.tenBit) === false) return [{ ...entry, max_bit_depth: 8 }];
		return [entry];
	});
	profile.audio = profile.audio.filter((entry) => supported(AUDIO_PROBES[entry.codec] ?? '') !== false || !AUDIO_PROBES[entry.codec]);
	profile.audio_passthrough = (profile.audio_passthrough ?? []).filter((codec) => profile.audio.some((a) => a.codec === codec));
	return profile;
}

let pending: Promise<void> | null = null;

/**
 * Sends the profile once per app start when it changed (an admin's manual edit is kept).
 * Failures retry on the next playback; the server falls back to its platform default.
 */
export function ensureCapabilities(): Promise<void> {
	// in a desktop browser (development) the profile would describe the PC, not a TV
	if (platform === 'web') return Promise.resolve();
	pending ??= syncCapabilities(app.session, tvProfile()).catch(() => {
		pending = null;
	});
	return pending;
}
