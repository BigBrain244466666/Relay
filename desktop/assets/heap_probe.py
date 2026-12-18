"""Opt-in Python allocation probe. No filenames, media data, or object contents leave this module."""
import threading
import time
import tracemalloc

_lock = threading.Lock()
_started = None
# Only disclose these known module names, not arbitrary paths or filenames.
_known = {'desktop.py', 'server.py', 'audio_route.py', 'audio_activity.py', 'media_proxy.py',
          'streaming.py', 'devices.py', 'disk_library.py', 'providers.py', 'track_level.py',
          'transfers.py', 'local_music.py', 'release_update.py', 'heap_probe.py', 'core_audio_abi.py'}

def probe(action):
    global _started
    with _lock:
        if action == 'start':
            if _started is not None:
                return {'error': 'Probe already running.'}
            if tracemalloc.is_tracing():
                return {'error': 'Another Python trace is active.'}
            tracemalloc.start(1)
            _started = time.monotonic()
            return {'active': True, 'note': 'Tracks new Python allocations only; excludes most native/CLR/GPU memory.'}
        if action not in ('stop', 'cancel'):
            return {'error': 'Unsupported probe action.'}
        if _started is None:
            return {'error': 'No probe running.'}
        try:
            if action == 'cancel':
                return {'active': False}
            current, peak = tracemalloc.get_traced_memory()
            overhead = tracemalloc.get_tracemalloc_memory()
            groups = {}
            # Snapshot only on explicit stop; do not run a profiler in normal playback.
            for stat in tracemalloc.take_snapshot().statistics('filename'):
                name = stat.traceback[0].filename.replace('\\', '/').rsplit('/', 1)[-1]
                name = name if name in _known else 'other Python and dependencies'
                groups[name] = groups.get(name, 0) + stat.size
            mib = lambda n: round(n / 1048576, 3)
            return {'active': False, 'elapsed_seconds': round(time.monotonic() - _started, 1),
                    'new_live_python_mib': mib(current), 'peak_new_python_mib': mib(peak),
                    'tracer_overhead_mib': mib(overhead),
                    'groups_mib': {k:mib(v) for k,v in sorted(groups.items(), key=lambda x:-x[1])},
                    'audio_abi_cache': __import__('core_audio_abi').cache_counts()}
        finally:
            tracemalloc.stop()
            _started = None
