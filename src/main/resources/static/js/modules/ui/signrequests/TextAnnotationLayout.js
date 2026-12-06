import {liberationSansWidths} from './LiberationSansWidths.js?version=@resource.version@';

// Keep the rules and integer font units identical to TextAnnotationLayout.java.
export function layoutTextAnnotation(text, fontSize, width) {
    if (!(fontSize > 0) || !(width > 2)) {
        throw new RangeError('Invalid text annotation dimensions');
    }
    const normalized = String(text).replace(/\r\n|\r/g, '\n');
    const limit = Math.floor((width - 2) * 1000 / fontSize + 0.000001);
    const lines = [];
    const offsets = [];
    let paragraphOffset = 0;
    for (const paragraph of normalized.split('\n')) {
        const characters = Array.from(paragraph);
        const units = characters.map(character => {
            if (character === '\t') return liberationSansWidths[32] * 4;
            const advance = liberationSansWidths[character.codePointAt(0)];
            if (advance == null || advance > limit) {
                throw new RangeError('Character does not fit in text annotation');
            }
            return advance;
        });
        const positions = [paragraphOffset];
        for (const character of characters) positions.push(positions.at(-1) + character.length);
        let start = 0;
        do {
            let end = start;
            let advance = 0;
            let lastBreak = start;
            while (end < characters.length && advance + units[end] <= limit) {
                advance += units[end];
                if (characters[end] === ' ' || characters[end] === '\t') lastBreak = end + 1;
                end++;
            }
            if (end < characters.length && lastBreak > start) end = lastBreak;
            lines.push(characters.slice(start, end).join(''));
            offsets.push(positions[start]);
            start = end;
        } while (start < characters.length);
        paragraphOffset += paragraph.length + 1;
    }
    const height = Math.ceil(lines.length * fontSize * 1.2 + 2);
    return {text: normalized, lines, offsets, height};
}

// A textarea displays explicit visual breaks; this map keeps those breaks out of textPart.
export function textAnnotationDisplay(layout) {
    let value = '';
    const offsets = [0];
    for (let line = 0; line < layout.lines.length; line++) {
        if (line > 0) {
            value += '\n';
            offsets.push(layout.offsets[line]);
        }
        let sourceOffset = layout.offsets[line];
        for (const character of layout.lines[line]) {
            if (character === '\t') {
                value += '    ';
                offsets.push(sourceOffset, sourceOffset, sourceOffset, sourceOffset + 1);
            } else {
                value += character;
                for (let unit = 0; unit < character.length; unit++) offsets.push(sourceOffset + unit + 1);
            }
            sourceOffset += character.length;
        }
    }
    return {value, offsets};
}

export function reconcileTextAnnotationInput(text, previous, value, selectionStart, selectionEnd) {
    let start = 0;
    while (start < previous.value.length && start < value.length && previous.value[start] === value[start]) start++;
    let oldEnd = previous.value.length;
    let newEnd = value.length;
    while (oldEnd > start && newEnd > start && previous.value[oldEnd - 1] === value[newEnd - 1]) {
        oldEnd--;
        newEnd--;
    }
    const rawStart = previous.offsets[start];
    const rawEnd = previous.offsets[oldEnd];
    const inserted = value.slice(start, newEnd);
    const rawText = text.slice(0, rawStart) + inserted + text.slice(rawEnd);
    const rawSelection = position => {
        if (position <= start) return previous.offsets[position];
        if (position <= newEnd) return rawStart + position - start;
        return previous.offsets[oldEnd + position - newEnd] + inserted.length - (rawEnd - rawStart);
    };
    return {text: rawText, selectionStart: rawSelection(selectionStart), selectionEnd: rawSelection(selectionEnd)};
}
