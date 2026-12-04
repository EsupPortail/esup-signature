/** Selection rules shared by the inspector and launch validation. Levels come from Java. */
export class SignatureModeSelection {
    constructor(storage, userId) {
        this.storage = storage;
        this.key = `esup-signature.mode.${userId}`;
        this.rememberKey = `esup-signature.mode.remember.${userId}`;
        try { this.remember = storage?.getItem(this.rememberKey) !== 'false'; }
        catch { this.remember = true; }
        this.preferred = this.read();
        this.explicit = null;
    }

    read() {
        if (!this.remember) return null;
        try { return this.storage?.getItem(this.key) || null; } catch { return null; }
    }

    setRemember(remember) {
        this.remember = Boolean(remember);
        if (!this.remember) {
            this.preferred = null;
            this.explicit = null;
        }
        try {
            this.storage?.setItem(this.rememberKey, String(this.remember));
            if (!this.remember) this.storage?.removeItem(this.key);
        } catch { /* Optional preference. */ }
    }

    compatible(mode, requiredLevel) {
        return Boolean(mode?.value && mode.available && Number.isFinite(mode.level)
            && mode.level >= requiredLevel);
    }

    choose(modes, requiredLevel) {
        const compatible = modes.filter(mode => this.compatible(mode, requiredLevel));
        return compatible.find(mode => mode.value === this.explicit)
            ?? compatible.find(mode => mode.value === this.preferred)
            ?? compatible.sort((a, b) => a.level - b.level)[0]
            ?? null;
    }

    select(value) { this.explicit = value; }

    commit(value) {
        if (!this.remember || !value || value !== this.explicit) return;
        try {
            this.storage?.setItem(this.key, value);
            this.preferred = value;
        } catch { /* Storage may be disabled by browser policy. */ }
    }
}

// A pending choice is scoped to this tab and these documents, never committed at NexU startup.
export function stageNexuPreference(selection, ids) {
    try {
        sessionStorage.removeItem('esup-signature.pending-mode');
        if (selection?.remember && selection.explicit === 'nexuCert') {
            sessionStorage.setItem('esup-signature.pending-mode', JSON.stringify({
                key: selection.key, rememberKey: selection.rememberKey,
                value: 'nexuCert', ids: ids.map(String), created: Date.now()
            }));
        }
    } catch { /* Optional preference. */ }
}

export function commitNexuPreference(ids) {
    try {
        const key = 'esup-signature.pending-mode';
        const pending = JSON.parse(sessionStorage.getItem(key) || 'null');
        sessionStorage.removeItem(key);
        if (pending && Date.now() - pending.created < 3600000
            && localStorage.getItem(pending.rememberKey) !== 'false'
            && pending.ids.length === ids.length && ids.every(id => pending.ids.includes(String(id)))) {
            localStorage.setItem(pending.key, pending.value);
        }
    } catch { /* Signing success must not depend on storage. */ }
}
