// Markup is defined in templates/fragments/widgets/client-templates.html and its includes.
let instance = 0;

export function cloneTemplate(id) {
    const template = document.getElementById(id);
    if (!(template instanceof HTMLTemplateElement)) {
        throw new Error(`Missing DOM template: ${id}`);
    }
    const fragment = template.content.cloneNode(true);
    const prefix = `${id}-instance-${++instance}`;
    fragment.querySelectorAll('div:not([id])').forEach((element, index) => {
        element.id = `${prefix}-div-${index}`;
    });
    return fragment;
}

export function templateHtml(id) {
    const template = document.getElementById(id);
    if (!(template instanceof HTMLTemplateElement)) {
        throw new Error(`Missing DOM template: ${id}`);
    }
    return template.innerHTML;
}
