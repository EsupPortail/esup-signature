(() => {
    if (!location.pathname.includes('/signrequests/') || !window.ResizeObserver
        || window.esResizeObserverDiagnostics) return;

    const NativeResizeObserver = window.ResizeObserver;
    const recent = [];
    const active = new Map();
    const timeline = [];
    const dimensionChanges = [];
    const lastSamples = new WeakMap();
    let samplingFrame = null;
    let mutationObserver = null;
    let sampledFrames = 0;
    let lastSampleAt = null;

    function sampleDimensions(reason) {
        const targets = new Map();
        for (const state of active.values()) {
            for (const element of state.targets.keys()) {
                if (!targets.has(element)) targets.set(element, []);
                targets.get(element).push(state.id);
            }
        }
        lastSampleAt = performance.now();
        for (const [element, observers] of targets) {
            const current = {rect: size(element), content: contentSize(element)};
            const previous = lastSamples.get(element) || null;
            if (JSON.stringify(current) !== JSON.stringify(previous)) {
                dimensionChanges.push({time: lastSampleAt, reason, target: describe(element), observers,
                    before: previous, after: current});
                if (dimensionChanges.length > 40) dimensionChanges.shift();
                lastSamples.set(element, current);
            }
        }
    }
    function sampleFrame() {
        samplingFrame = null;
        sampledFrames++;
        sampleDimensions('animation-frame');
        if (active.size > 0) samplingFrame = window.requestAnimationFrame(sampleFrame);
    }
    function startSampling() {
        if (samplingFrame == null) samplingFrame = window.requestAnimationFrame(sampleFrame);
        if (mutationObserver == null) {
            mutationObserver = new MutationObserver(() => sampleDimensions('dom-mutation'));
            mutationObserver.observe(document.documentElement, {subtree: true, childList: true,
                attributes: true, attributeFilter: ['class', 'style', 'hidden', 'width', 'height']});
        }
    }
    function stopSamplingIfIdle() {
        if (active.size > 0) return;
        window.cancelAnimationFrame(samplingFrame);
        samplingFrame = null;
        mutationObserver?.disconnect();
        mutationObserver = null;
    }
    function record(type, details = {}) {
        timeline.push({type, time: performance.now(), ...details});
        if (timeline.length > 24) timeline.shift();
    }
    window.addEventListener('error', event => {
        record('error-received', {eventTime: event.timeStamp, resizeObserver: String(event.message).startsWith('ResizeObserver loop')});
        sampleDimensions('error-received');
    });
    const observations = new WeakMap();
    let pdfEvent = null;
    for (const name of ['renderFinished', 'renderFailed', 'es-signrequest-workspace-ready']) {
        document.addEventListener(name, () => { pdfEvent = {name, time: performance.now()}; });
    }
    let sequence = 0;
    const source = document.currentScript?.src || '';
    function describe(element) {
        return (element.tagName + '#' + element.id + '.' + Array.from(element.classList).join('.')).slice(0, 180);
    }
    function size(element) {
        const rect = element.getBoundingClientRect();
        return [Math.round(rect.width * 100) / 100, Math.round(rect.height * 100) / 100];
    }
    function contentSize(element) {
        const style = getComputedStyle(element);
        let width = parseFloat(style.width);
        let height = parseFloat(style.height);
        if (style.boxSizing === 'border-box') {
            width -= (parseFloat(style.paddingLeft) || 0) + (parseFloat(style.paddingRight) || 0)
                + (parseFloat(style.borderLeftWidth) || 0) + (parseFloat(style.borderRightWidth) || 0);
            height -= (parseFloat(style.paddingTop) || 0) + (parseFloat(style.paddingBottom) || 0)
                + (parseFloat(style.borderTopWidth) || 0) + (parseFloat(style.borderBottomWidth) || 0);
        }
        // Classic scrollbars occupy part of the CSS content area.
        if (Number.isFinite(element.offsetWidth) && Number.isFinite(element.clientWidth)) {
            width -= Math.max(0, Math.round(element.offsetWidth - element.clientWidth
                - (parseFloat(style.borderLeftWidth) || 0) - (parseFloat(style.borderRightWidth) || 0)));
        }
        if (Number.isFinite(element.offsetHeight) && Number.isFinite(element.clientHeight)) {
            height -= Math.max(0, Math.round(element.offsetHeight - element.clientHeight
                - (parseFloat(style.borderTopWidth) || 0) - (parseFloat(style.borderBottomWidth) || 0)));
        }
        if (!Number.isFinite(width) || !Number.isFinite(height)) return null;
        return [Math.max(0, width), Math.max(0, height)];
    }
    function notificationAge(time) {
        if (time == null) return null;
        return Math.round(performance.now() - time);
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
            const state = {id, origin, targets: new Map()};
            super(function (entries, observer) {
                sampleDimensions('callback-before');
                for (const entry of entries) {
                    const target = state.targets.get(entry.target);
                    if (target) {
                        target.lastNotified = [entry.contentRect.width, entry.contentRect.height];
                        target.lastRect = size(entry.target);
                        target.time = performance.now();
                    }
                }
                const targets = entries.slice(0, 3).map(entry => ({
                    target: describe(entry.target), before: size(entry.target)
                }));
                const trace = {id, origin, calls: ++calls, time: performance.now(), targets};
                recent.push(trace);
                if (recent.length > 8) recent.shift();
                try {
                    return callback.call(this, entries, observer);
                } finally {
                    sampleDimensions('callback-after');
                    targets.forEach((target, index) => {
                        target.after = size(entries[index].target);
                    });
                }
            });
            observations.set(this, state);
        }
        observe(element, options) {
            super.observe(element, options);
            const state = observations.get(this);
            if (!state.targets.has(element)) {
                state.targets.set(element, {lastNotified: null, lastRect: null, time: null});
            }
            active.set(this, state);
            sampleDimensions('observe');
            startSampling();
        }
        unobserve(element) {
            super.unobserve(element);
            const state = observations.get(this);
            state.targets.delete(element);
            if (state.targets.size === 0) active.delete(this);
            stopSamplingIfIdle();
        }
        disconnect() {
            super.disconnect();
            observations.get(this).targets.clear();
            active.delete(this);
            stopSamplingIfIdle();
        }
    };
    window.esResizeObserverDiagnostics = () => ({
        source,
        userAgent: navigator.userAgent.slice(0, 250),
        viewport: [innerWidth, innerHeight, devicePixelRatio],
        observersCreated: sequence,
        capturedAt: performance.now(),
        dimensionSampling: {sampledFrames, lastSampleAt, limit: 40},
        dimensionChanges: dimensionChanges.map(change => ({...change})),
        timeline: timeline.map(event => ({...event})),
        observed: Array.from(active.values(), state => ({
            id: state.id,
            origin: state.origin,
            targets: Array.from(state.targets, ([element, target]) => ({
                target: describe(element), connected: element.isConnected, current: size(element), currentContent: contentSize(element),
                lastNotified: target.lastNotified, lastRect: target.lastRect,
                ageMs: notificationAge(target.time)
            }))
        })),
        pdf: {
            documentState: document.readyState,
            busy: document.getElementById('es-id-pdf')?.getAttribute('aria-busy') ?? null,
            progressVisible: document.getElementById('es-id-pdf-progress-bar')?.classList.contains('es-progress-visible') === true,
            renderMode: document.body?.classList.contains('es-pdf-render-mode') === true,
            uiReady: document.body?.classList.contains('es-signrequest-ui-ready') === true,
            errorVisible: document.getElementById('es-id-pdf-render-error') != null,
            size: document.getElementById('es-id-pdf') && size(document.getElementById('es-id-pdf')),
            canvases: document.getElementById('es-id-pdf')?.querySelectorAll('canvas').length || 0,
            lastEvent: pdfEvent
        },
        recent: recent.map(trace => ({...trace, ageMs: Math.round(performance.now() - trace.time)}))
    });
    window.esResizeObserverDiagnostics.record = record;
})();
