results => {
    // Supplement axe's bgGradient limitation; never override a measured failure.
    const rgb = value => {
        const match = value.match(/^rgba?\(\s*([\d.]+)[, ]+([\d.]+)[, ]+([\d.]+)(?:\s*[,/]\s*([\d.]+))?\s*\)$/);
        if (!match || (match[4] !== undefined && Number(match[4]) !== 1)) return null;
        return match.slice(1, 4).map(Number);
    };
    const transparent = value => value === 'rgba(0, 0, 0, 0)';
    const luminance = color => color.map(component => {
        const value = component / 255;
        if (value <= 0.04045) return value / 12.92;
        return ((value + 0.055) / 1.055) ** 2.4;
    }).reduce((sum, value, index) => sum + value * [0.2126, 0.7152, 0.0722][index], 0);
    const assess = node => {
        if (node.target.length !== 1 || typeof node.target[0] !== 'string'
            || node.any.length !== 1 || node.all.length || node.none.length
            || node.any[0].id !== 'color-contrast' || node.any[0].data?.messageKey !== 'bgGradient') return null;
        const element = document.querySelector(node.target[0]);
        if (!element || element.children.length || !element.textContent.trim()) return null;
        const foreground = rgb(getComputedStyle(element).color);
        if (!foreground) return null;
        let gradient = null;
        let host = null;
        for (let ancestor = element; ancestor; ancestor = ancestor.parentElement) {
            const style = getComputedStyle(ancestor);
            if (Number(style.opacity) !== 1 || style.filter !== 'none' || style.backdropFilter !== 'none'
                || style.mixBlendMode !== 'normal' || style.textShadow !== 'none'
                || style.maskImage !== 'none' || style.webkitTextFillColor !== style.color) return null;
            for (const pseudo of ['::before', '::after']) {
                const content = getComputedStyle(ancestor, pseudo).content;
                if (content !== 'none' && content !== 'normal') return null;
            }
            if (!host && style.backgroundImage !== 'none') {
                if (!style.backgroundImage.startsWith('linear-gradient(')
                    || style.backgroundSize !== 'auto' || style.backgroundClip !== 'border-box'
                    || style.backgroundBlendMode !== 'normal' || style.backgroundPosition !== '0% 0%') return null;
                gradient = style.backgroundImage;
                host = ancestor;
            } else if (!host && !transparent(style.backgroundColor)) {
                return null;
            }
        }
        if (!host) return null;
        // Only a single, opaque sRGB linear gradient, with ordinary stop positions.
        const colors = [...gradient.matchAll(/rgba?\([^)]*\)/g)].map(match => rgb(match[0]));
        const remainder = gradient.replace(/rgba?\([^)]*\)/g, 'COLOR');
        if (colors.length < 2 || colors.some(color => !color)
            || !/^linear-gradient\((?:(?:[-\d.]+deg|to (?:left|right|top|bottom)(?: (?:left|right|top|bottom))?)\s*,\s*)?COLOR(?:\s+[-\d.]+%)?(?:\s*,\s*COLOR(?:\s+[-\d.]+%)?)+\)$/.test(remainder)) return null;
        const range = document.createRange();
        range.selectNodeContents(element);
        const backgroundBox = host.getBoundingClientRect();
        for (const rect of range.getClientRects()) {
            if (rect.left < backgroundBox.left || rect.top < backgroundBox.top
                || rect.right > backgroundBox.right || rect.bottom > backgroundBox.bottom) return null;
            for (const x of [rect.left + 1, (rect.left + rect.right) / 2, rect.right - 1]) {
                const hit = document.elementFromPoint(x, (rect.top + rect.bottom) / 2);
                if (hit !== element) return null;
            }
        }
        const minimum = [0, 1, 2].map(index => Math.min(...colors.map(color => color[index])));
        const maximum = [0, 1, 2].map(index => Math.max(...colors.map(color => color[index])));
        const low = luminance(minimum);
        const high = luminance(maximum);
        const text = luminance(foreground);
        let lowerBoundRatio = 1;
        if (text < low) lowerBoundRatio = (low + 0.05) / (text + 0.05);
        else if (text > high) lowerBoundRatio = (text + 0.05) / (high + 0.05);
        const expected = Number.parseFloat(node.any[0].data.expectedContrastRatio);
        if (!Number.isFinite(expected) || lowerBoundRatio < expected) return null;
        return {method: 'opaque-srgb-gradient-bounds', gradient, foreground,
            minimum, maximum, lowerBoundRatio, expectedContrastRatio: expected};
    };
    results.gradientAssessments ||= [];
    for (const rule of results.incomplete || []) {
        if (rule.id !== 'color-contrast') continue;
        const remaining = [];
        for (const node of rule.nodes) {
            const proof = assess(node);
            if (!proof) {
                remaining.push(node);
                continue;
            }
            results.gradientAssessments.push({target: node.target, ...proof, originalNode: node});
            let passed = results.passes.find(candidate => candidate.id === rule.id);
            if (!passed) {
                passed = {...rule, nodes: []};
                results.passes.push(passed);
            }
            const resolved = structuredClone(node);
            delete resolved.failureSummary;
            delete resolved.any[0].message;
            resolved.any[0].data = {...proof, contrastRatio: proof.lowerBoundRatio};
            passed.nodes.push(resolved);
        }
        rule.nodes = remaining;
    }
    results.incomplete = (results.incomplete || []).filter(rule => rule.nodes.length > 0);
    return results;
}
