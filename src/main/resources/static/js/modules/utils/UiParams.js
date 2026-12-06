import {EventFactory} from "./EventFactory.js?version=@resource.version@";

export class UiParams extends EventFactory {

    constructor() {
        super();
        this.params;
        this.getParamsFromServer();
        this.initListeners();
    }

    initListeners() {
    }

    getCsrfConfig() {
        const token = document.querySelector('meta[name="_csrf"]')?.getAttribute('content');
        const headerName = document.querySelector('meta[name="_csrf_header"]')?.getAttribute('content');
        if (token && headerName) {
            return {
                [headerName]: token,
                'X-Requested-With': 'XMLHttpRequest'
            };
        }
        return {
            'X-Requested-With': 'XMLHttpRequest'
        };
    }

    async getParamsFromServer() {
        try {
            const response = await fetch('/ws-secure/ui/ui-data', {
                headers: {Accept: 'application/json', 'X-Requested-With': 'XMLHttpRequest'}
            });
            if (!response.ok) throw new Error(`HTTP ${response.status}`);
            const data = await response.json();
            this.assignParams(data?.preferences || {});
        } catch (error) {
            console.debug('Unable to load UI preferences', error);
        }
    }

    assignParams(data) {
        this.params = data;
        console.debug("debug - " + this.params);
        this.fireEvent("ready", ['ok']);
    }

    async set(key, value) {
        const response = await fetch('/ws-secure/ui/ui-data/preferences/' + encodeURIComponent(key) + '/' + encodeURIComponent(value), {
            method: 'PUT',
            headers: {...this.getCsrfConfig(), Accept: 'application/json'}
        });
        if (!response.ok) throw new Error(`HTTP ${response.status}`);
        if (response.status === 204) return null;
        return response.headers.get('content-type')?.includes('application/json')
            ? await response.json() : await response.text();
    }

    get(name) {
        return this.params[name];
    }

}