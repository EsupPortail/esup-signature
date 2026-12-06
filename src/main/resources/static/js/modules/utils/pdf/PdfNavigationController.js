import {layoutPosition} from "../DomGeometry.js?version=@resource.version@";

export class PdfNavigationController {

    constructor(viewer) {
        this.viewer = viewer;
        this.scrollFrame = null;
    }

    getWorkspaceElement() {
        return document.getElementById('es-id-workspace-pdf');
    }

    getScrollTop() {
        const workspace = this.getWorkspaceElement();
        return workspace ? workspace.scrollTop : window.scrollY;
    }

    getViewportHeight() {
        const workspace = this.getWorkspaceElement();
        return workspace ? workspace.clientHeight : window.innerHeight;
    }

    getScrollLeft() {
        const workspace = this.getWorkspaceElement();
        return workspace ? workspace.scrollLeft : window.scrollX;
    }

    scrollToPosition(top, behavior = 'auto') {
        cancelAnimationFrame(this.scrollFrame);
        this.scrollFrame = null;
        const workspace = this.getWorkspaceElement();
        if (workspace) {
            workspace.scrollTo({
                top: Math.max(0, top),
                left: 0,
                behavior: behavior,
            });
            return;
        }
        window.scrollTo({
            top: Math.max(0, top),
            left: 0,
            behavior: behavior,
        });
    }

    animateScrollToPosition(top, duration = 100, left = this.getScrollLeft()) {
        cancelAnimationFrame(this.scrollFrame);
        const startTop = this.getScrollTop();
        const startLeft = this.getScrollLeft();
        const targetTop = Math.max(0, top);
        const workspace = this.getWorkspaceElement() || window;
        const start = performance.now();
        const step = now => {
            const progress = Math.min(1, (now - start) / duration);
            const eased = (1 - Math.cos(Math.PI * progress)) / 2;
            workspace.scrollTo({top: startTop + (targetTop - startTop) * eased,
                left: startLeft + (left - startLeft) * eased, behavior: 'instant'});
            this.scrollFrame = null;
            if (progress < 1) this.scrollFrame = requestAnimationFrame(step);
        };
        this.scrollFrame = requestAnimationFrame(step);
    }

    getPageRelativeTop(pageNum) {
        const page = document.getElementById("es-id-page_" + pageNum);
        if (page == null) return 0;
        const firstPage = document.getElementById("es-id-page_1");
        return Math.round(layoutPosition(page).top - layoutPosition(firstPage).top);
    }

    getPageTopInPdf(pageNum) {
        return Math.round(layoutPosition(document.getElementById("es-id-page_" + pageNum)).top);
    }

    getPageLeftInPdf(pageNum) {
        return Math.round(layoutPosition(document.getElementById("es-id-page_" + pageNum)).left);
    }

    getVisiblePages() {
        const visiblePages = [];
        const scrollTop = this.getScrollTop();
        const scrollBottom = scrollTop + this.getViewportHeight();

        for (let i = 1; i <= this.viewer.numPages; i++) {
            const pageElement = document.getElementById(`es-id-page_${i}`);
            if (pageElement) {
                const elementTop = this.getPageRelativeTop(i);
                const elementBottom = elementTop + pageElement.offsetHeight;
                if (elementBottom > scrollTop && elementTop < scrollBottom) {
                    visiblePages.push(i);
                }
            }
        }
        return visiblePages;
    }

    restoreScrolling() {
        let newScrolling = Math.round(this.viewer.saveScrolling * this.viewer.scale);
        this.scrollToPosition(newScrolling);
    }

    checkCurrentPage(e) {
        let numPages = this.viewer.pdfDoc.numPages;

        for(let i = 1; i < numPages + 1; i++) {
            let pagePos = this.getPageRelativeTop(i);

            if(e > pagePos - 250) {
                this.viewer.pageNum = i;
                document.getElementById('es-id-page-num').value = this.viewer.pageNum;
                if((this.viewer.pageNum === this.viewer.numPages || this.viewer.numPages === 1) && !this.viewer.viewed) {
                    this.viewer.viewed = true;
                    this.viewer.fireEvent("reachEnd", ['ok'])
                }
            }
        }
    }

    scrollToPage(num) {
        const page = document.getElementById("es-id-page_" + num);
        if (page != null) {
            let scrollTo = this.getPageRelativeTop(num);
            this.animateScrollToPosition(scrollTo);
        }
    }

    prevPage() {
        this.viewer.fireEvent("beforeChange", ['prev']);
        if (!this.isFirstPage()) {
            this.viewer.pageNum--;
        }
        this.scrollToPage(this.viewer.pageNum);
        return true;
    }

    nextPage() {
        if (this.isLastPage()) {
            return false;
        }
        this.viewer.pageNum++;
        this.scrollToPage(this.viewer.pageNum);
        return true;
    }

    isFirstPage() {
        return this.viewer.pageNum <= 1;
    }

    isLastPage() {
        return this.viewer.pageNum >= this.viewer.numPages;
    }

    focusField(field) {
        if (field == null) return;
        if (field.type === "radio") this.highlightRadio(field);
        field.focus();
        const bounds = field.getBoundingClientRect();
        const workspace = this.getWorkspaceElement();
        if (workspace != null) {
            const workspaceBounds = workspace.getBoundingClientRect();
            this.animateScrollToPosition(bounds.top - workspaceBounds.top + workspace.scrollTop - 170, 400, 0);
            return;
        }
        this.animateScrollToPosition(bounds.top + window.scrollY - 170, 400, bounds.left + window.scrollX);
    }

    highlightRadio(field) {
        for (const radio of document.getElementsByName(field.name)) {
            let count = 0;
            const flashInterval = setInterval(() => {
                radio.classList.toggle('highlight');
                if (count > 4) {
                    clearInterval(flashInterval);
                    radio.classList.remove('highlight');
                }
                count++;
            }, 1000);
        }
    }
}
