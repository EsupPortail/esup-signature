/* Konva owns interaction geometry; HTML retains editing, focus and business controls.
 * The callback payload deliberately preserves the placement contract used by the viewer.
 */
(() => {
    const states = new WeakMap();
    const dropTargets = new Map();
    const handleViews = globalThis.placementHandleViews ??= new Map();
    const anchors = {n: 'top-center', ne: 'top-right', e: 'middle-right', se: 'bottom-right',
        s: 'bottom-center', sw: 'bottom-left', w: 'middle-left', nw: 'top-left'};
    let sequence = 0;
    let active = null;
    let hoveredAnchor = null;
    let cursorBeforeAnchor = null;
    let cursorElement = null;
    let cursorElementBeforeAnchor = null;

    function stateFor(element) {
        if (!states.has(element)) states.set(element, {});
        return states.get(element);
    }

    function invoke(element, options, name, event, ui) {
        if (typeof options[name] === 'function') return options[name].call(element, event, ui);
    }

    function getPoint(event) {
        if (event.touches?.length) return event.touches[0];
        if (event.changedTouches?.length) return event.changedTouches[0];
        return event;
    }

    function outerSize(element, dimension) {
        const style = getComputedStyle(element);
        let value = parseFloat(style[dimension]);
        if (!Number.isFinite(value)) {
            if (dimension === 'height') {
                return element.offsetHeight;
            }
            return element.offsetWidth;
        }
        let sides = ['Left', 'Right'];
        if (dimension === 'height') sides = ['Top', 'Bottom'];
        if (style.boxSizing !== 'border-box') {
            for (const side of sides) value += (parseFloat(style['padding' + side]) || 0) + (parseFloat(style['border' + side + 'Width']) || 0);
        }
        return value;
    }

    function offset(element) {
        const rect = element.getBoundingClientRect();
        return {left: rect.left + window.scrollX, top: rect.top + window.scrollY};
    }

    function applyPosition(element, position) {
        element.style.left = position.left + 'px';
        element.style.top = position.top + 'px';
    }

    function applySize(element, size) {
        const style = getComputedStyle(element);
        for (const dimension of ['width', 'height']) {
            let value = size[dimension];
            let sides = ['Left', 'Right'];
            if (dimension === 'height') sides = ['Top', 'Bottom'];
            if (style.boxSizing !== 'border-box') {
                for (const side of sides) value -= (parseFloat(style['padding' + side]) || 0) + (parseFloat(style['border' + side + 'Width']) || 0);
            }
            element.style[dimension] = Math.max(0, value) + 'px';
        }
    }

    function payload(element) {
        // CSS coordinates stay in the offset parent's layout space, unlike .position()
        // which includes scrolling and ancestor transforms in its measurements.
        const style = getComputedStyle(element);
        let left = Number.parseFloat(style.left);
        let top = Number.parseFloat(style.top);
        if (!Number.isFinite(left)) left = element.offsetLeft - (Number.parseFloat(style.marginLeft) || 0);
        if (!Number.isFinite(top)) top = element.offsetTop - (Number.parseFloat(style.marginTop) || 0);
        const position = {left, top};
        const size = {width: outerSize(element, 'width'), height: outerSize(element, 'height')};
        return {helper: element, draggable: element, position: {...position}, size: {...size},
            originalPosition: {...position}, originalSize: {...size}, offset: offset(element)};
    }

    function createScene(element) {
        const container = document.createElement('div');
        container.id = `es-placement-scene-${++sequence}`;
        container.setAttribute('aria-hidden', 'true');
        Object.assign(container.style, {position: 'fixed', left: '0', top: '0', pointerEvents: 'none', opacity: '0'});
        document.body.append(container);
        // This scene computes geometry only; a viewport-sized bitmap would redraw
        // millions of invisible pixels on every pointer move.
        const stage = new Konva.Stage({container, width: 1, height: 1});
        const layer = new Konva.Layer({listening: false});
        const rect = element.getBoundingClientRect();
        const shape = new Konva.Rect({x: rect.left, y: rect.top, width: rect.width, height: rect.height});
        stage.add(layer);
        layer.add(shape);
        return {stage, layer, shape, rect, container};
    }

    function disposeHandles(element) {
        const view = handleViews.get(element);
        if (view == null) return;
        view.resizeObserver.disconnect();
        view.mutationObserver.disconnect();
        view.anchorController?.abort();
        view.cancelRefresh();
        view.stage.destroy();
        view.container.remove();
        handleViews.delete(element);
    }

    function renderHandles(element, options) {
        disposeHandles(element);
        // Reserve canvas space for the frame padding and the painted anchors.
        const padding = 11;
        const container = document.createElement('div');
        container.id = `es-placement-transformer-${++sequence}`;
        container.className = 'es-placement-transformer';
        container.setAttribute('aria-hidden', 'true');
        if (options.disabled === true) container.style.filter = 'grayscale(1)';
        Object.assign(container.style, {position: 'absolute', left: `${-padding}px`, top: `${-padding}px`,
            pointerEvents: 'none', zIndex: '90'});
        element.append(container);
        const stage = new Konva.Stage({container, width: 1, height: 1});
        const layer = new Konva.Layer({listening: true});
        const shape = new Konva.Rect({x: padding, y: padding, listening: false});
        stage.add(layer);
        layer.add(shape);
        const directions = (options.handles ?? 'e, s, se').split(',').map(direction => direction.trim());
        const stroke = getComputedStyle(element).getPropertyValue('--bs-primary').trim() || '#0d6efd';
        const borderStrokeWidth = 1.5;
        let framePadding = 1;
        if (element.classList.contains('es-cross-text')) {
            framePadding = 3;
        }
        const transformer = new Konva.Transformer({nodes: [shape], rotateEnabled: false,
            padding: framePadding,
            borderStroke: stroke,
            borderStrokeWidth,
            anchorStroke: stroke,
            borderDash: [4, 4],
            anchorCornerRadius: 5,
            enabledAnchors: directions.map(direction => anchors[direction])});
        layer.add(transformer);
        const border = transformer.findOne('.back');
        border.listening(false);
        border.sceneFunc(function (context, shape) {
            if (transformer.borderEnabled()) {
                const padding = transformer.padding();
                context.beginPath();
                context.roundRect(-padding, -padding, shape.width() + padding * 2,
                    shape.height() + padding * 2, 4);
                context.fillStrokeShape(shape);
            }
        });
        let refreshFrame = null;
        function cancelRefresh() {
            window.cancelAnimationFrame(refreshFrame);
            refreshFrame = null;
        }
        function scheduleRefresh() {
            if (refreshFrame != null) return;
            // Canvas and handle writes must run outside observer notification delivery.
            refreshFrame = window.requestAnimationFrame(refresh);
        }
        function refresh() {
            cancelRefresh();
            let locked = element.classList.contains('es-resize-locked');
            if (typeof options.isLocked === 'function') locked = options.isLocked();
            if (options.disabled === true) locked = true;
            let borderStroke = stroke;
            if (locked && (options.disabled === true || !element.classList.contains('es-cross'))) {
                borderStroke = getComputedStyle(element).getPropertyValue('--color-adb5bd').trim() || '#adb5bd';
            }
            transformer.borderStroke(borderStroke);
            if (locked && element.classList.contains('es-cross') && options.disabled !== true) {
                transformer.opacity(0.5);
            } else {
                transformer.opacity(1);
            }
            transformer.resizeEnabled(!locked);
            const width = outerSize(element, 'width');
            const height = outerSize(element, 'height');
            stage.size({width: width + padding * 2, height: height + padding * 2});
            // An absolutely positioned child is relative to the parent's padding box.
            shape.position({x: padding - element.clientLeft, y: padding - element.clientTop});
            shape.size({width, height});
            layer.draw();
        }
        const resizeObserver = new ResizeObserver(scheduleRefresh);
        resizeObserver.observe(element);
        const mutationObserver = new MutationObserver(scheduleRefresh);
        mutationObserver.observe(element, {attributes: true, attributeFilter: ['class']});
        handleViews.set(element, {container, stage, transformer, resizeObserver, mutationObserver, refresh, cancelRefresh});
        refresh();
    }

    function resizeDirectionAt(element, event) {
        const view = handleViews.get(element);
        if (view == null || view.transformer.resizeEnabled() !== true) return null;
        const point = getPoint(event);
        const bounds = view.container.getBoundingClientRect();
        if (bounds.width === 0 || bounds.height === 0) return null;
        const intersection = view.stage.getIntersection({
            x: (point.clientX - bounds.left) * view.stage.width() / bounds.width,
            y: (point.clientY - bounds.top) * view.stage.height() / bounds.height
        });
        if (intersection == null) return null;
        for (const [direction, anchor] of Object.entries(anchors)) {
            if (intersection.hasName(anchor)) return direction;
        }
        return null;
    }

    function resizeCursor(direction) {
        if (direction.includes('n') && direction.includes('e')) return 'ne-resize';
        if (direction.includes('n') && direction.includes('w')) return 'nw-resize';
        if (direction.includes('s') && direction.includes('e')) return 'se-resize';
        if (direction.includes('s') && direction.includes('w')) return 'sw-resize';
        if (direction === 'n') return 'n-resize';
        if (direction === 's') return 's-resize';
        if (direction === 'e') return 'e-resize';
        return 'w-resize';
    }

    function resizeAnchorAt(event) {
        let candidate = null;
        let candidateZIndex = -Infinity;
        for (const [element, view] of handleViews) {
            const direction = resizeDirectionAt(element, event);
            if (direction == null) continue;
            const zIndex = Number.parseInt(getComputedStyle(element).zIndex, 10);
            const stackingOrder = Number.isFinite(zIndex) ? zIndex : 0;
            if (candidate == null || stackingOrder >= candidateZIndex) {
                candidate = {element, view, direction};
                candidateZIndex = stackingOrder;
            }
        }
        return candidate;
    }

    function startResizeFromAnchor(event) {
        const candidate = resizeAnchorAt(event);
        if (candidate == null || (candidate.view.pointerAnchorStart === true && event.type !== 'mousedown')) return;
        event.preventDefault();
        event.stopPropagation();
        candidate.view.onAnchorStart(candidate.direction, event);
    }

    function startResizeFromPointer(event) {
        const candidate = resizeAnchorAt(event);
        if (candidate == null || candidate.view.pointerAnchorStart !== true) return;
        event.preventDefault();
        event.stopPropagation();
        candidate.view.onAnchorStart(candidate.direction, event);
    }

    function updateAnchorCursor(event) {
        const candidate = resizeAnchorAt(event);
        const nextAnchor = candidate == null ? null : `${candidate.element.id}:${candidate.direction}`;
        const nextCursor = candidate == null ? null : resizeCursor(candidate.direction);
        const nextCursorElement = candidate == null ? null : document.elementFromPoint(event.clientX, event.clientY);
        if (nextAnchor === hoveredAnchor && nextCursorElement === cursorElement) return;
        if (cursorElement != null) cursorElement.style.cursor = cursorElementBeforeAnchor;
        if (hoveredAnchor == null && nextAnchor != null) cursorBeforeAnchor = document.body.style.cursor;
        hoveredAnchor = nextAnchor;
        if (candidate == null) {
            if (cursorBeforeAnchor != null) document.body.style.cursor = cursorBeforeAnchor;
            cursorBeforeAnchor = null;
            cursorElement = null;
            cursorElementBeforeAnchor = null;
        } else {
            document.body.style.cursor = nextCursor;
            cursorElement = nextCursorElement;
            cursorElementBeforeAnchor = cursorElement.style.cursor;
            cursorElement.style.cursor = nextCursor;
        }
    }

    function intersect(first, second) {
        return first.right >= second.left && first.left <= second.right
            && first.bottom >= second.top && first.top <= second.bottom;
    }

    function updateDrops(element, event, ui, finish = false) {
        const rect = element.getBoundingClientRect();
        for (const [target, state] of dropTargets) {
            if (!target.isConnected) {
                dropTargets.delete(target);
                continue;
            }
            const options = state.options;
            let accepted = !options.disabled && target !== element && !element.contains(target)
                && target.getClientRects().length > 0;
            if (accepted && options.accept) {
                if (typeof options.accept === 'function') accepted = options.accept.call(target, element);
                else accepted = element.matches(options.accept);
            }
            const bounds = target.getBoundingClientRect();
            let inside = false;
            if (accepted && options.tolerance === 'touch') inside = intersect(rect, bounds);
            else if (accepted) {
                const x = (rect.left + rect.right) / 2;
                const y = (rect.top + rect.bottom) / 2;
                inside = x >= bounds.left && x <= bounds.right && y >= bounds.top && y <= bounds.bottom;
            }
            if (inside && !state.over) invoke(target, options, 'over', event, ui);
            if (!inside && state.over) invoke(target, options, 'out', event, ui);
            state.over = inside;
            if (options.hoverClass) target.classList.toggle(options.hoverClass, inside && !finish);
            if (inside && finish) invoke(target, options, 'drop', event, ui);
            if (finish) state.over = false;
        }
    }

    function captureContainment(options) {
        if (!options.containment) return null;
        const target = document.querySelector(options.containment);
        if (target == null) return null;
        const style = getComputedStyle(target);
        let width = target.clientWidth;
        let height = target.clientHeight;
        if (style.overflowX !== 'hidden' && style.overflowX !== 'clip') width = Math.max(width, target.scrollWidth);
        if (style.overflowY !== 'hidden' && style.overflowY !== 'clip') height = Math.max(height, target.scrollHeight);
        // Capture the content extent before moving the overlay: its tools and
        // handles must not enlarge the allowed area as the pointer moves.
        return {target, width, height};
    }

    function containmentBounds(scene) {
        const containment = scene.containment;
        if (containment == null) return null;
        const target = containment.target;
        const rect = target.getBoundingClientRect();
        const scaleX = rect.width / target.offsetWidth;
        const scaleY = rect.height / target.offsetHeight;
        const left = rect.left + (target.clientLeft - target.scrollLeft) * scaleX;
        const top = rect.top + (target.clientTop - target.scrollTop) * scaleY;
        const width = containment.width * scaleX;
        const height = containment.height * scaleY;
        return {left, top, width, height, right: left + width, bottom: top + height};
    }

    function constrain(options, ui, scene, delta) {
        const scaleX = scene.rect.width / ui.originalSize.width;
        const scaleY = scene.rect.height / ui.originalSize.height;
        if (options.snap) {
            const tolerance = options.snapTolerance ?? 20;
            for (const target of document.querySelectorAll(options.snap)) {
                const rect = target.getBoundingClientRect();
                let left = scene.rect.left + (ui.position.left - ui.originalPosition.left) * scaleX - delta.x;
                let top = scene.rect.top + (ui.position.top - ui.originalPosition.top) * scaleY - delta.y;
                const width = ui.size.width * scaleX;
                const height = ui.size.height * scaleY;
                if (Math.abs(left - rect.left) <= tolerance) ui.position.left += (rect.left - left) / scaleX;
                else if (Math.abs(left + width - rect.right) <= tolerance) ui.position.left += (rect.right - left - width) / scaleX;
                if (Math.abs(top - rect.top) <= tolerance) ui.position.top += (rect.top - top) / scaleY;
                else if (Math.abs(top + height - rect.bottom) <= tolerance) ui.position.top += (rect.bottom - top - height) / scaleY;
            }
        }
        const bounds = containmentBounds(scene);
        if (bounds != null) {
            const minLeft = ui.originalPosition.left + (bounds.left - scene.rect.left + delta.x) / scaleX;
            const minTop = ui.originalPosition.top + (bounds.top - scene.rect.top + delta.y) / scaleY;
            ui.position.left = Math.max(minLeft, Math.min(ui.position.left, minLeft + bounds.width / scaleX - ui.size.width));
            ui.position.top = Math.max(minTop, Math.min(ui.position.top, minTop + bounds.height / scaleY - ui.size.height));
        }
    }

    function start(element, kind, event, direction) {
        const state = stateFor(element)[kind];
        if (active != null || state == null || state.options.disabled || event.button > 0) return;
        if (kind === 'resize' && element.classList.contains('es-resize-locked')) return;
        const options = state.options;
        if (kind === 'drag' && (event.target.closest(options.cancel ?? 'input, textarea, button, select, option')
            || (options.handle && !event.target.closest(options.handle)))) return;
        if (event.cancelable) event.preventDefault();
        const scene = createScene(element);
        scene.containment = captureContainment(options);
        const ui = payload(element);
        const point = getPoint(event);
        const initialScroll = {x: window.scrollX, y: window.scrollY};
        const scrollParents = [];
        for (let parent = element.parentElement; parent != null; parent = parent.parentElement) {
            const style = getComputedStyle(parent);
            if (parent !== document.scrollingElement && /auto|scroll/.test(style.overflowX + style.overflowY)
                && (parent.scrollHeight > parent.clientHeight || parent.scrollWidth > parent.clientWidth)) {
                scrollParents.push({element: parent, left: parent.scrollLeft, top: parent.scrollTop});
            }
        }
        let started = false;
        let ended = false;
        function scrollDelta() {
            let x = window.scrollX - initialScroll.x;
            let y = window.scrollY - initialScroll.y;
            for (const parent of scrollParents) {
                if (parent.element !== document.scrollingElement) {
                    x += parent.element.scrollLeft - parent.left;
                    y += parent.element.scrollTop - parent.top;
                }
            }
            return {x, y};
        }
        function anchorResize() {
            ui.position.left = ui.originalPosition.left;
            ui.position.top = ui.originalPosition.top;
            if (direction.includes('w')) ui.position.left += ui.originalSize.width - ui.size.width;
            if (direction.includes('n')) ui.position.top += ui.originalSize.height - ui.size.height;
        }
        function applyGeometry(resizeEvent) {
            const delta = scrollDelta();
            const scaleX = scene.rect.width / ui.originalSize.width;
            const scaleY = scene.rect.height / ui.originalSize.height;
            ui.position.left = ui.originalPosition.left + (scene.shape.x() - scene.rect.left + delta.x) / scaleX;
            ui.position.top = ui.originalPosition.top + (scene.shape.y() - scene.rect.top + delta.y) / scaleY;
            ui.size.width = scene.shape.width() * scene.shape.scaleX() / scaleX;
            ui.size.height = scene.shape.height() * scene.shape.scaleY() / scaleY;
            if (kind === 'resize') anchorResize();
            constrain(options, ui, scene, delta);
            applyPosition(element, ui.position);
            if (kind === 'resize') {
                invoke(element, options, 'resize', resizeEvent, ui);
                anchorResize();
                applySize(element, ui.size);
                applyPosition(element, ui.position);
            } else {
                invoke(element, options, 'drag', resizeEvent, ui);
                updateDrops(element, resizeEvent, ui);
            }
            // Keep Konva's raw pointer geometry independent of snap and business
            // size limits. Feeding corrections back into its Transformer causes drift.
            ui.offset = offset(element);
        }
        function cleanup() {
            document.removeEventListener('mousemove', move);
            document.removeEventListener('touchmove', move);
            window.removeEventListener('mouseup', finish);
            window.removeEventListener('touchend', finish);
            window.removeEventListener('touchcancel', finish);
            window.removeEventListener('blur', finish);
            scene.stage.destroy();
            scene.container.remove();
            element.classList.remove('es-placement-dragging');
            active = null;
        }
        function finish(endEvent) {
            if (ended) return;
            ended = true;
            if (scene.shape.isDragging()) scene.shape.stopDrag();
            if (started) {
                if (kind === 'drag') updateDrops(element, endEvent, ui, true);
                invoke(element, options, 'stop', endEvent, ui);
            }
            cleanup();
        }
        function move(moveEvent) {
            if (moveEvent.cancelable) moveEvent.preventDefault();
            if (!started && kind === 'drag') {
                const current = getPoint(moveEvent);
                if (Math.abs(current.clientX - point.clientX) + Math.abs(current.clientY - point.clientY) < 3) return;
                started = true;
                scene.stage.setPointersPositions(event);
                scene.shape.startDrag({evt: event});
                element.classList.add('es-placement-dragging');
                invoke(element, options, 'start', event, ui);
            }
            if (started && options.scroll) {
                const current = getPoint(moveEvent);
                for (const parent of scrollParents) {
                    const bounds = parent.element.getBoundingClientRect();
                    if (current.clientY > bounds.bottom - 20) parent.element.scrollTop += 20;
                    else if (current.clientY < bounds.top + 20) parent.element.scrollTop -= 20;
                    if (current.clientX > bounds.right - 20) parent.element.scrollLeft += 20;
                    else if (current.clientX < bounds.left + 20) parent.element.scrollLeft -= 20;
                    break;
                }
                if (scrollParents.length === 0) {
                    if (current.clientY > window.innerHeight - 20) window.scrollBy(0, 20);
                    else if (current.clientY < 20) window.scrollBy(0, -20);
                    if (current.clientX > window.innerWidth - 20) window.scrollBy(20, 0);
                    else if (current.clientX < 20) window.scrollBy(-20, 0);
                }
            }
        }
        active = {element, kind, finish};
        scene.shape.on('dragmove', e => applyGeometry(e.evt));
        document.addEventListener('mousemove', move);
        document.addEventListener('touchmove', move, {passive: false});
        window.addEventListener('mouseup', finish);
        window.addEventListener('touchend', finish);
        window.addEventListener('touchcancel', finish);
        window.addEventListener('blur', finish);
        if (kind === 'resize') {
            started = true;
            invoke(element, options, 'start', event, ui);
            const stroke = getComputedStyle(element).getPropertyValue('--bs-primary').trim() || '#0d6efd';
            const transformer = new Konva.Transformer({nodes: [scene.shape], rotateEnabled: false,
                padding: scene.rect.width / ui.originalSize.width,
                borderStroke: stroke,
                anchorStroke: stroke,
                borderDash: [4, 4],
                anchorCornerRadius: 5,
                flipEnabled: false, keepRatio: options.aspectRatio === true,
                enabledAnchors: [anchors[direction]], boundBoxFunc: (oldBox, newBox) => {
                    if (options.aspectRatio === true) {
                        const ratio = scene.rect.width / scene.rect.height;
                        if (direction === 'n' || direction === 's') newBox.width = newBox.height * ratio;
                        else if (direction === 'e' || direction === 'w') newBox.height = newBox.width / ratio;
                    }
                    const bounds = containmentBounds(scene);
                    if (bounds != null && (newBox.x < bounds.left || newBox.y < bounds.top
                        || newBox.x + newBox.width > bounds.right || newBox.y + newBox.height > bounds.bottom)) return oldBox;
                    const width = newBox.width * ui.originalSize.width / scene.rect.width;
                    const height = newBox.height * ui.originalSize.height / scene.rect.height;
                    const changesWidth = direction.includes('e') || direction.includes('w') || options.aspectRatio === true;
                    const changesHeight = direction.includes('n') || direction.includes('s') || options.aspectRatio === true;
                    if (changesWidth && (width < (options.minWidth ?? 10) || width > (options.maxWidth ?? Infinity))) return oldBox;
                    if (changesHeight && (height < (options.minHeight ?? 10) || height > (options.maxHeight ?? Infinity))) return oldBox;
                    return newBox;
                }});
            scene.layer.add(transformer);
            scene.shape.on('transform', e => applyGeometry(e.evt));
            scene.stage.setPointersPositions(event);
            let eventName = 'mousedown';
            if (event.type === 'touchstart') eventName = 'touchstart';
            transformer.findOne('.' + anchors[direction]).fire(eventName, {evt: event});
        }
    }

    function widget(kind, className) {
        return function (element, command, key, value) {
            if (element == null) return;
            const state = stateFor(element);
            if (typeof command === 'string') {
                const current = state[kind];
                if (current == null) return;
                if (command === 'destroy') {
                    if (active?.element === element && active.kind === kind) active.finish(new Event('cancel'));
                    current.controller?.abort();
                    if (kind === 'resize') disposeHandles(element);
                    if (current.options.hoverClass) element.classList.remove(current.options.hoverClass);
                    delete state[kind];
                    dropTargets.delete(element);
                    element.classList.remove(className);
                    return;
                }
                if (command === 'option') current.options[key] = value;
                if (command === 'enable') current.options.disabled = false;
                if (command === 'disable') {
                    current.options.disabled = true;
                    if (active?.element === element && active.kind === kind) active.finish(new Event('cancel'));
                }
                if (kind === 'resize' && handleViews.has(element)) {
                    const container = handleViews.get(element).container;
                    container.style.filter = '';
                    if (current.options.disabled === true) container.style.filter = 'grayscale(1)';
                    handleViews.get(element).refresh();
                }
                return;
            }
            if (state[kind] != null) widget(kind, className)(element, 'destroy');
            const current = {options: command ?? {}, controller: new AbortController()};
            if (kind === 'drag') current.options = {scroll: true, ...current.options};
            state[kind] = current;
            element.classList.add(className);
            if (kind === 'drop') {
                dropTargets.set(element, current);
                return;
            }
            const signal = current.controller.signal;
            if (kind === 'drag') {
                element.addEventListener('mousedown', event => start(element, kind, event), {signal});
                element.addEventListener('touchstart', event => start(element, kind, event), {signal, passive: false});
            } else {
                renderHandles(element, current.options);
                handleViews.get(element).onAnchorStart = (direction, event) => start(element, kind, event, direction);
            }
        };
    }
    globalThis.placementInteractions = {
        handles(element, options) {
            if (element == null) return;
            renderHandles(element, options);
            if (typeof options.onAnchorStart === 'function') {
                const view = handleViews.get(element);
                view.onAnchorStart = options.onAnchorStart;
                view.pointerAnchorStart = true;
            }
        },
        drag: widget('drag', 'es-placement-draggable'),
        resize: widget('resize', 'es-placement-resizable'),
        drop: widget('drop', 'es-placement-droppable')
    };

    window.addEventListener('mousedown', startResizeFromAnchor, true);
    window.addEventListener('touchstart', startResizeFromAnchor, {capture: true, passive: false});
    window.addEventListener('pointerdown', startResizeFromPointer, true);
    window.addEventListener('mousemove', updateAnchorCursor, true);

    // Detached PDF pages must not retain drop targets or active document listeners.
    new MutationObserver(() => {
        for (const [element, view] of handleViews) {
            if (!element.isConnected || !view.container.isConnected) disposeHandles(element);
        }
        for (const target of dropTargets.keys()) {
            if (!target.isConnected) dropTargets.delete(target);
        }
        if (active != null && !active.element.isConnected) active.finish(new Event('cancel'));
    }).observe(document.documentElement, {childList: true, subtree: true});
})();
