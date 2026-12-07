(() => {
    if (!location.pathname.includes('/signrequests/') || !window.ResizeObserver
        || window.esResizeObserverDiagnostics) return;

    const NativeResizeObserver = window.ResizeObserver;
    const recent = [];
    let sequence = 0;
    const source = document.currentScript?.src || '';
    function describe(element) {
        return (element.tagName + '#' + element.id + '.' + Array.from(element.classList).join('.')).slice(0, 180);
    }
    function size(element) {
        const rect = element.getBoundingClientRect();
        return [Math.round(rect.width * 100) / 100, Math.round(rect.height * 100) / 100];
    }
    window.ResizeObserver = class extends NativeResizeObserver {
        constructor(callback) {
            // Preserve the native constructor's validation of the callback.
            if (typeof callback !== 'function') {
                super(callback);
                return;
            }
            const id = ++sequence;
            const origin = (new Error().stack || '').slice(0, 700);
            let calls = 0;
            super(function (entries, observer) {
                const targets = entries.slice(0, 3).map(entry => ({
                    target: describe(entry.target), before: size(entry.target)
                }));
                const trace = {id, origin, calls: ++calls, time: performance.now(), targets};
                recent.push(trace);
                if (recent.length > 8) recent.shift();
                try {
                    return callback.call(this, entries, observer);
                } finally {
                    targets.forEach((target, index) => {
                        target.after = size(entries[index].target);
                    });
                }
            });
        }
    };
    window.esResizeObserverDiagnostics = () => ({
        source,
        userAgent: navigator.userAgent.slice(0, 250),
        viewport: [innerWidth, innerHeight, devicePixelRatio],
        observersCreated: sequence,
        recent: recent.map(trace => ({...trace, ageMs: Math.round(performance.now() - trace.time)}))
    });
})();
