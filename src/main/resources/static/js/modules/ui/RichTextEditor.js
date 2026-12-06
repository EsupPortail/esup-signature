// Load the engine only on pages containing rich text fields.
export async function initRichTextEditors(root = document) {
    const fields = Array.from(root.querySelectorAll('textarea.es-rich-text')).filter(field => !field.dataset.richTextReady);
    if (!fields.length) {
        return;
    }
    let tiptap;
    try {
        tiptap = await import("./Tiptap.js?version=@resource.version@");
    } catch (error) {
        for (const field of fields) {
            const toolbar = document.getElementById(field.id + '-toolbar');
            if (toolbar && !document.getElementById(field.id + '-load-error')) {
                const notice = document.createElement('p');
                notice.id = field.id + '-load-error';
                notice.className = 'alert alert-warning';
                notice.setAttribute('role', 'alert');
                notice.textContent = toolbar.dataset.loadError;
                field.before(notice);
            }
        }
        return;
    }
    const {Editor, Node, StarterKit, Image, TableKit, TextStyleKit, TextAlign} = tiptap;
    const Video = Node.create({
        name: 'video', group: 'block', atom: true,
        addAttributes() {
            return {src: {default: null}};
        },
        parseHTML() {
            return [{tag: 'iframe[src]', getAttrs: element => {
                const src = videoUrl(element.getAttribute('src'));
                if (src) {
                    return {src};
                }
                return false;
            }}];
        },
        renderHTML({node}) {
            return ['iframe', {src: videoUrl(node.attrs.src), allowfullscreen: 'true', title: node.attrs.src}];
        }
    });
    for (const field of fields) {
        const toolbar = document.getElementById(field.id + '-toolbar');
        if (!toolbar) {
            continue;
        }
        document.getElementById(field.id + '-load-error')?.remove();
        const host = document.createElement('div');
        host.id = field.id + '-editor';
        host.className = 'es-rich-text-editor border border-top-0 rounded-bottom';
        field.before(host);
        const sync = (notify = true) => {
            if (editor.isEmpty) {
                field.value = '';
            } else {
                field.value = editor.getHTML();
            }
            field.setCustomValidity('');
            if (notify) {
                field.dispatchEvent(new Event('input', {bubbles: true}));
            }
        };
        const editor = new Editor({
            element: host,
            extensions: [StarterKit.configure({link: {openOnClick: false}}), Image.configure({
                allowBase64: true,
                resize: {
                    enabled: true,
                    directions: ['top-left', 'top-right', 'bottom-left', 'bottom-right'],
                    minWidth: 50,
                    minHeight: 50,
                    alwaysPreserveAspectRatio: true
                }
            }), TableKit, TextStyleKit, TextAlign.configure({types: ['heading', 'paragraph']}), Video],
            content: field.value,
            editorProps: {attributes: {role: 'textbox', 'aria-multiline': 'true', 'aria-label': toolbar.dataset.editor}},
            onUpdate: sync,
            onTransaction: () => {
                toolbar.querySelectorAll('button[data-command]').forEach(button => {
                    const command = button.dataset.command;
                    let active;
                    if (['left', 'center', 'right', 'justify'].includes(command)) {
                        active = editor.isActive({textAlign: command});
                    } else if (['bold', 'italic', 'underline', 'bulletList', 'orderedList'].includes(command)) {
                        active = editor.isActive(command);
                    } else {
                        return;
                    }
                    button.classList.toggle('active', active);
                    button.setAttribute('aria-pressed', String(active));
                });
            }
        });
        // Keep native form validation on the textarea; focus the visible editor.
        if (editor.isEmpty) {
            field.value = '';
        }
        field.hidden = true;
        field.dataset.richTextReady = 'true';
        document.querySelectorAll('label[for="' + field.id + '"]').forEach(label => {
            label.addEventListener('click', event => {
                event.preventDefault();
                editor.commands.focus();
            });
        });
        field.addEventListener('invalid', event => {
            event.preventDefault();
            editor.commands.focus();
            if (field.required && editor.isEmpty) {
                window.alert(toolbar.dataset.required);
            }
        });
        if (field.form) {
            field.form.addEventListener('submit', () => sync(false));
            field.form.addEventListener('reset', () => window.setTimeout(() => {
                editor.commands.setContent(field.value, {emitUpdate: false});
            }, 0));
        }
        const imageFile = document.getElementById(field.id + '-image-file');
        imageFile.addEventListener('change', () => {
            const file = imageFile.files[0];
            if (file && file.type.startsWith('image/')) {
                const reader = new FileReader();
                reader.addEventListener('load', () => editor.chain().focus().setImage({src: reader.result, alt: file.name}).run());
                reader.readAsDataURL(file);
            }
            imageFile.value = '';
        });
        toolbar.addEventListener('click', event => {
            const button = event.target.closest('button[data-command]');
            if (button) {
                runCommand(editor, button.dataset.command, button.dataset.value, toolbar, imageFile);
            }
        });
        toolbar.addEventListener('change', event => {
            const control = event.target.closest('[data-command]');
            if (control) {
                runCommand(editor, control.dataset.command, control.value, toolbar, imageFile);
            }
        });
        toolbar.hidden = false;
    }
}

function safeUrl(value, protocols) {
    try {
        const url = new URL(value);
        if (protocols.includes(url.protocol)) {
            return url.href;
        }
    } catch (error) {
        return null;
    }
    return null;
}

function videoUrl(value) {
    const address = safeUrl(value, ['https:']);
    if (!address) {
        return null;
    }
    const url = new URL(address);
    let id;
    if (['www.youtube.com', 'youtube.com', 'www.youtube-nocookie.com'].includes(url.hostname)) {
        id = url.searchParams.get('v');
        if (url.pathname.startsWith('/embed/')) {
            id = url.pathname.slice(7);
        }
    } else if (url.hostname === 'youtu.be') {
        id = url.pathname.slice(1);
    }
    if (id && /^[\w-]{11}$/.test(id)) {
        return 'https://www.youtube-nocookie.com/embed/' + id;
    }
    if (['vimeo.com', 'www.vimeo.com', 'player.vimeo.com'].includes(url.hostname)) {
        const match = url.pathname.match(/^\/(?:video\/)?(\d+)$/);
        if (match) {
            return 'https://player.vimeo.com/video/' + match[1];
        }
    }
    return null;
}

function runCommand(editor, command, value, toolbar, imageFile) {
    const chain = editor.chain().focus();
    const toggles = {bold: 'toggleBold', italic: 'toggleItalic', underline: 'toggleUnderline', bulletList: 'toggleBulletList', orderedList: 'toggleOrderedList', undo: 'undo', redo: 'redo', unlink: 'unsetLink'};
    if (toggles[command]) {
        chain[toggles[command]]().run();
    } else if (command === 'clear') {
        chain.unsetAllMarks().clearNodes().run();
    } else if (['left', 'center', 'right', 'justify'].includes(command)) {
        chain.setTextAlign(command).run();
    } else if (command === 'indent') {
        chain.sinkListItem('listItem').run();
    } else if (command === 'outdent') {
        chain.liftListItem('listItem').run();
    } else if (command === 'color') {
        chain.setColor(value).run();
    } else if (command === 'backgroundColor') {
        chain.setBackgroundColor(value).run();
    } else if (command === 'style') {
        if (value.startsWith('heading')) {
            chain.setHeading({level: Number(value.slice(-1))}).run();
        } else if (value === 'blockquote') {
            chain.toggleBlockquote().run();
        } else if (value === 'codeBlock') {
            chain.toggleCodeBlock().run();
        } else {
            chain.setParagraph().run();
        }
    } else if (command === 'imageFile') {
        imageFile.click();
    } else if (['link', 'image', 'video'].includes(command)) {
        const entered = window.prompt(toolbar.dataset[command + 'Prompt']);
        if (!entered) {
            return;
        }
        let url;
        if (command === 'video') {
            url = videoUrl(entered);
        } else if (command === 'link') {
            url = safeUrl(entered, ['http:', 'https:', 'mailto:']);
        } else {
            url = safeUrl(entered, ['https:']);
        }
        if (!url) {
            window.alert(toolbar.dataset.invalidUrl);
            return;
        }
        if (command === 'link') {
            if (editor.state.selection.empty) {
                chain.insertContent({type: 'text', text: url, marks: [{type: 'link', attrs: {href: url}}]}).run();
            } else {
                chain.setLink({href: url}).run();
            }
        } else if (command === 'image') {
            chain.setImage({src: url}).run();
        } else {
            chain.insertContent({type: 'video', attrs: {src: url}}).run();
        }
    } else if (command === 'table' && value) {
        if (value === 'insertTable') {
            const rows = Number(window.prompt(toolbar.dataset.rowsPrompt, '3'));
            const cols = Number(window.prompt(toolbar.dataset.colsPrompt, '3'));
            if (Number.isInteger(rows) && rows > 0 && rows <= 20 && Number.isInteger(cols) && cols > 0 && cols <= 10) {
                chain.insertTable({rows, cols, withHeaderRow: true}).run();
            }
        } else if (['addRowAfter', 'addColumnAfter', 'deleteRow', 'deleteColumn', 'mergeCells', 'splitCell', 'deleteTable'].includes(value)) {
            chain[value]().run();
        }
    }
}
