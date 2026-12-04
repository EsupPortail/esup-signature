import {test} from 'node:test';
import assert from 'node:assert/strict';
import {syncSignLevelRange} from '../../main/resources/static/js/modules/ui/SignLevelUi.js';

function select(value) {
    return {
        value,
        classList: {contains: () => false},
        options: ['simple', 'advanced', 'qualified'].map(value => {
            let disabled = false;
            return {
                value,
                writes: 0,
                get disabled() { return disabled; },
                set disabled(next) { disabled = next; this.writes++; }
            };
        })
    };
}

test('repeated range synchronization does not retrigger SlimSelect attribute observers', () => {
    const minimum = select('advanced');
    const maximum = select('simple');
    syncSignLevelRange(minimum, maximum);
    assert.equal(maximum.value, 'advanced');
    assert.equal(maximum.options[0].disabled, true);
    const writes = [...minimum.options, ...maximum.options].map(option => option.writes);
    syncSignLevelRange(minimum, maximum);
    assert.deepEqual([...minimum.options, ...maximum.options].map(option => option.writes), writes);
});
