import {cloneTemplate} from "../utils/DomTemplates.js?version=@resource.version@";
const userParamsForm = document.getElementById('es-id-user-params-form');
                    const saveButton = document.getElementById('saveButton');
                    const nameInput = document.getElementById('name');
                    const firstnameInput = document.getElementById('firstname');
                    const userParamsIdInput = document.getElementById('es-id-user-params-id');
                    const eraseButton = document.getElementById('es-id-erase');
                    const drawOnMobileButton = document.getElementById('es-id-draw-on-mobile-btn');
                    const csrfToken = document.querySelector('meta[name="_csrf"]')?.getAttribute('content') || '';
                    const csrfHeader = document.querySelector('meta[name="_csrf_header"]')?.getAttribute('content') || 'X-CSRF-TOKEN';
                    if (userParamsForm && saveButton) {
                    const currentUserType = document.body.dataset.esupUserType || 'user';
                    const userType = currentUserType === 'external' ? 'otp' : 'user';
                    const addSignImageModal = document.getElementById('es-id-add-sign-image');
                    const modalMobileSignToken = document.getElementById('es-id-modal-mobile-sign-token');
                    const drawTab = document.getElementById('es-id-draw-tab');
                    const uploadTab = document.getElementById('es-id-upload-tab');
                        const signRequestId = addSignImageModal?.dataset.signRequestId || null;
                        if (signRequestId) {
                            addSignImageModal.addEventListener('shown.bs.modal', () => {
                                const activeTab = document.querySelector('#es-id-sign-tabs .nav-link.active');
                                if (activeTab && activeTab.id === 'es-id-draw-tab') {
                                    window.dispatchEvent(new Event('resize'));
                                }
                            });

                            document.querySelectorAll('#es-id-sign-tabs button[data-bs-toggle="tab"]').forEach(tabEl => {
                                tabEl.addEventListener('shown.bs.tab', (event) => {
                                    if (event.target.id === 'es-id-draw-tab') {
                                        window.dispatchEvent(new Event('resize'));
                                    }
                                });
                            });
                        }
                    const modalSignaturesContainer = document.getElementById('es-id-modal-signatures-container');
                    const navbarUserSignaturesContent = document.getElementById('es-id-navbar-user-signatures-content');
                    const initialSignImages = JSON.parse(document.getElementById('es-id-signrequest-sign-images-json')?.value || '[]');
                    let currentUserSignatureState = null;
                    let mobileCheckInterval = null;
                    let currentMobileToken = null;
                    let selectedExistingSignImageNumber = null;
                    let mobileLinkGeneration = 0;
                    let mobilePreviewApplied = false;
                    let mobilePreviewRequested = false;
                    let mobilePreviewSignatureBase64 = null;
                    let mobilePreviewSource = 'draw';
                    let lastReceivedPreviewTimestamp = null;
                    function refreshImportedSignaturePreview() {
                        if (selectedExistingSignImageNumber != null || !drawTab.classList.contains('active')) {
                            return;
                        }
                        window.userUi?.refreshImportedSignaturePreview();
                        updateSaveButtonState();
                    }

                    function selectExistingSignature(signImageNumber) {
                        const previousSelection = selectedExistingSignImageNumber;
                        selectedExistingSignImageNumber = signImageNumber;
                        modalSignaturesContainer.querySelectorAll('input[name="signatureChoice"]').forEach(input => {
                            const selected = Number.parseInt(input.value, 10) === signImageNumber;
                            input.checked = selected;
                            input.nextElementSibling.classList.toggle('border-primary', selected);
                            input.nextElementSibling.classList.toggle('bg-primary-subtle', selected);
                        });
                        const selected = signImageNumber != null;
                        document.getElementById('es-id-sign-pad').classList.toggle('opacity-50', selected);
                        document.getElementById('es-id-sign-pad').classList.toggle('pe-none', selected);
                        const signaturePad = window.userUi?.userSignaturePad;
                        if (signaturePad && selected) {
                            const selectedInput = modalSignaturesContainer.querySelector('input[name="signatureChoice"]:checked');
                            signaturePad.setCanvasBackground(selectedInput.nextElementSibling.querySelector('img').src);
                            signaturePad.hidePlaceholder();
                        } else if (signaturePad && previousSelection != null) {
                            signaturePad.setCanvasBackground(signaturePad.signImageBase64Val);
                            if (!signaturePad.signImageBase64Val && signaturePad.signaturePad.isEmpty()) {
                                signaturePad.showPlaceholder();
                            }
                        }
                        signaturePad?.setDrawingLocked(selected);
                        if (!selected) {
                            refreshImportedSignaturePreview();
                        }
                        updateSaveButtonState();
                    }

                    function updateSaveButtonState() {
                        const activeTab = document.querySelector('#es-id-sign-tabs .nav-link.active');
                        if (!activeTab) return;
                        const signPad = document.getElementById('es-id-sign-pad');
                        const vanillaUpload = document.getElementById('es-id-vanilla-upload');
                        const cropDiv = document.getElementById('es-id-crop-div');
                        const signImageBase64 = document.getElementById('es-id-sign-image-base64');
                        const hasSignaturePayload = `${signImageBase64?.value || ''}`.trim() !== '';

                        if ((activeTab.id === 'es-id-draw-tab' && (!signPad || signPad.classList.contains('d-none') || signPad.style.display === 'none'))) {
                            saveButton.classList.add('d-none');
                            saveButton.disabled = true;
                        } else if (activeTab.id === 'es-id-upload-tab' && (!vanillaUpload || vanillaUpload.value === '') && (!cropDiv || cropDiv.style.display === 'none')) {
                            saveButton.classList.add('d-none');
                            saveButton.disabled = true;
                        } else {
                            saveButton.classList.remove('d-none');
                            saveButton.replaceChildren(cloneTemplate('es-id-sign-use-image-template'));
                            saveButton.disabled = !hasSignaturePayload && selectedExistingSignImageNumber == null;
                        }
                    }

                    async function autoSave() {
                        if (nameInput.value !== "" && firstnameInput.value !== "") {
                            const formData = new FormData(userParamsForm);
                            const submitUrl = '/ws-secure/ui/profile';
                            if (signRequestId) {
                                formData.append('signRequestId', signRequestId);
                            }
                            try {
                                const response = await fetch(submitUrl, {
                                    method: 'POST',
                                    headers: {
                                        [csrfHeader]: csrfToken,
                                        'X-Requested-With': 'XMLHttpRequest',
                                        'Accept': 'application/json'
                                    },
                                    body: formData
                                });
                                if (response.ok) {
                                    updateLiveUserState(await response.json());
                                    dispatchDocumentEvent('userSignatureUpdated', currentUserSignatureState);
                                }
                            } catch (error) {
                                console.debug('Unable to save user profile', error);
                            }
                        }
                    }

                    function readUiMe() {
                        try {
                            return JSON.parse(sessionStorage.getItem('uiMe') || 'null');
                        } catch (e) {
                            return null;
                        }
                    }

                    const getUiProfile = uiMe => uiMe?.authUser || uiMe?.user || null;
                    const dispatchDocumentEvent = (name, detail) => document.dispatchEvent(new CustomEvent(name, {detail}));

                    function hydrateModalFromUiMe(uiMe) {
                        const profile = getUiProfile(uiMe);
                        if (!profile) {
                            return;
                        }
                        if (userParamsIdInput && profile.id != null) {
                            userParamsIdInput.value = profile.id;
                        }
                        if (nameInput && !nameInput.value) {
                            nameInput.value = profile.name || '';
                        }
                        if (firstnameInput && !firstnameInput.value) {
                            firstnameInput.value = profile.firstname || '';
                        }
                        updateLiveUserState({
                            ...currentUserSignatureState,
                            firstname: firstnameInput?.value || profile.firstname || '',
                            name: nameInput?.value || profile.name || '',
                            email: profile.email || currentUserSignatureState?.email || '',
                            signImageIds: Array.isArray(uiMe?.userImagesIds) ? uiMe.userImagesIds : (currentUserSignatureState?.signImageIds || []),
                            signImages: currentUserSignatureState?.signImages || initialSignImages
                        });
                    }

                    function enrichUserState(userState) {
                        if (!userState) {
                            return null;
                        }
                        const signImageIds = Array.isArray(userState.signImageIds) ? userState.signImageIds : [];
                        const signImages = Array.isArray(userState.signImages) ? userState.signImages : [];
                        const generatedSignImageNumber = signImages.length > signImageIds.length ? signImageIds.length : null;
                        const parapheSignImageNumber = generatedSignImageNumber != null && signImages.length > generatedSignImageNumber + 1
                            ? generatedSignImageNumber + 1
                            : null;
                        return {
                            ...userState,
                            signImageIds,
                            signImages,
                            generatedSignImageNumber,
                            parapheSignImageNumber
                        };
                    }

                    function validateIdentityFields() {
                        const isValid = userParamsForm.checkValidity();
                        if (!isValid) {
                            userParamsForm.reportValidity();
                        }
                        return isValid;
                    }

                    function stopMobileSignaturePolling() {
                        if (mobileCheckInterval !== null) {
                            window.clearInterval(mobileCheckInterval);
                            mobileCheckInterval = null;
                        }
                    }

                    function resetMobileSignStatus() {
                        [document.getElementById('es-id-sign-request-mobile-sign-modal-status')].filter(Boolean).forEach(element => {
                            element.classList.add('d-none');
                            element.classList.remove('alert-success', 'alert-danger', 'alert-warning');
                            element.replaceChildren();
                        });
                    }

                    function showMobileSignStatus(message, level) {
                        [document.getElementById('es-id-sign-request-mobile-sign-modal-status')].filter(Boolean).forEach(element => {
                            element.classList.remove('d-none', 'alert-success', 'alert-danger', 'alert-warning');
                            element.classList.add(...('alert-' + level).split(/\s+/));
                            element.textContent = message;
                        });
                    }

                    function lockLocalDrawing() {
                        const canvasElement = document.getElementById('es-id-canvas');
                        const signPadLabelElement = document.getElementById('es-id-sign-pad-label');
                        if (canvasElement) {
                            canvasElement.style.pointerEvents = 'none';
                            canvasElement.style.opacity = '0.6';
                        }
                        if (signPadLabelElement) {
                            signPadLabelElement.textContent = 'Une signature mobile a été chargée. Réinitialisez la signature pour dessiner à nouveau ici.';
                        }
                    }

                    function unlockLocalDrawing() {
                        const canvasElement = document.getElementById('es-id-canvas');
                        const signPadLabelElement = document.getElementById('es-id-sign-pad-label');
                        if (canvasElement) {
                            canvasElement.style.pointerEvents = '';
                            canvasElement.style.opacity = '';
                        }
                        if (signPadLabelElement) {
                            signPadLabelElement.textContent = 'Vous pouvez dessiner une signature dans le rectangle ci dessous';
                        }
                    }

                    function clearMobilePreviewState(options = {}) {
                        if (mobilePreviewApplied && (options.clearToken || options.clearToken === undefined)) {
                            // If a preview was applied, we keep the token and polling to allow multiple sends
                            // unless it's a forced reset (e.g. error or user explicitly wants to restart)
                            if (!options.force) {
                                return;
                            }
                        }
                        stopMobileSignaturePolling();
                        mobilePreviewApplied = false;
                        mobilePreviewRequested = false;
                        mobilePreviewSignatureBase64 = null;
                        mobilePreviewSource = 'draw';
                        if (options.clearToken) {
                            lastReceivedPreviewTimestamp = null;
                            currentMobileToken = null;
                        }
                        if (modalMobileSignToken) {
                            modalMobileSignToken.value = '';
                        }
                        unlockLocalDrawing();
                    }

                    function applyMobileSignaturePreview(signImageBase64, signatureSource = 'draw') {
                        selectExistingSignature(null);
                        if (!signImageBase64) {
                            return;
                        }

                        signatureSource = signatureSource === 'photo' ? 'photo' : 'draw';

                        if (!window.userUi || typeof window.userUi.applyMobileSignaturePreview !== 'function') {
                            showMobileSignStatus('Signature reçue mais impossible de l’afficher automatiquement dans cette fenêtre.', 'warning');
                            return;
                        }

                        mobilePreviewApplied = true;
                        mobilePreviewRequested = false;
                        mobilePreviewSignatureBase64 = signImageBase64;
                        mobilePreviewSource = signatureSource;
                        if (modalMobileSignToken) {
                            modalMobileSignToken.value = currentMobileToken || '';
                        }
                        window.userUi.applyMobileSignaturePreview(signImageBase64, signatureSource);
                        if (signatureSource === 'draw') {
                            lockLocalDrawing();
                        }
                        showMobileSignStatus(signatureSource === 'photo'
                            ? 'Photo reçue. Recadrez-la puis enregistrez votre signature.'
                            : 'Signature reçue. Vérifiez l’aperçu avant de valider.', 'success');
                        // stopMobileSignaturePolling();  // Keep polling to allow multiple sends
                        startMobileSignaturePolling(); // Restart polling after applying preview to be sure it's running
                    }

                    async function fetchMobileSignaturePreview() {
                        if (!currentMobileToken || mobilePreviewRequested) {
                            return;
                        }

                        mobilePreviewRequested = true;
                        const generation = mobileLinkGeneration;
                        try {
                            const response = await fetch('/public/mobile-sign/' + encodeURIComponent(currentMobileToken) + '/preview', {
                                method: 'GET',
                                headers: {
                                    'X-Requested-With': 'XMLHttpRequest',
                                    Accept: "application/json"
                                },
                                cache: 'no-store'
                            });
                            if (!response.ok) {
                                const error = new Error(`HTTP ${response.status}`);
                                if (response.headers.get('content-type')?.includes('application/json')) {
                                    error.responseJSON = await response.json();
                                }
                                throw error;
                            }
                            const payload = await response.json();
                            if (generation !== mobileLinkGeneration) {
                                return;
                            }
                            mobilePreviewRequested = false;
                            if (payload && payload.success && payload.signImageBase64) {
                                applyMobileSignaturePreview(payload.signImageBase64, payload.signatureSource);
                                return;
                            }
                            showMobileSignStatus('La signature mobile a été détectée, mais son aperçu est indisponible.', 'warning');
                        } catch (xhr) {
                            mobilePreviewRequested = false;
                            let message = 'Erreur lors de la récupération de la signature mobile.';
                            if (xhr && xhr.responseJSON && xhr.responseJSON.message) {
                                message = xhr.responseJSON.message;
                            }
                            showMobileSignStatus(message, 'warning');
                        }
                    }

                    async function pollMobileTokenStatus() {
                        if (!currentMobileToken) {
                            return;
                        }

                        const generation = mobileLinkGeneration;
                        try {
                            const response = await fetch('/public/mobile-sign/' + encodeURIComponent(currentMobileToken) + '/status', {
                                method: 'GET',
                                headers: {
                                    'X-Requested-With': 'XMLHttpRequest',
                                    Accept: "application/json"
                                },
                                cache: 'no-store'
                            });
                            if (!response.ok) {
                                throw new Error(`HTTP ${response.status}`);
                            }
                            const payload = await response.json();
                            if (generation !== mobileLinkGeneration) {
                                return;
                            }
                            if (payload && payload.used) {
                                stopMobileSignaturePolling();
                                showMobileSignStatus('Ce lien a déjà été utilisé. Générez-en un nouveau si besoin.', 'warning');
                                return;
                            }
                            if (payload && payload.previewAvailable && !mobilePreviewRequested) {
                                if (payload.previewTimestamp != null && payload.previewTimestamp !== lastReceivedPreviewTimestamp) {
                                    lastReceivedPreviewTimestamp = payload.previewTimestamp;
                                    fetchMobileSignaturePreview();
                                }
                            }
                            if (payload && payload.valid === false) {
                                stopMobileSignaturePolling();
                                showMobileSignStatus(payload.message || 'Ce lien n’est plus valide. Veuillez en générer un nouveau.', 'warning');
                            }
                        } catch (error) {
                            stopMobileSignaturePolling();
                            showMobileSignStatus('Erreur lors de la vérification du lien mobile.', 'warning');
                        }
                    }

                    function startMobileSignaturePolling() {
                        stopMobileSignaturePolling();
                        mobileCheckInterval = window.setInterval(function() {
                            pollMobileTokenStatus();
                        }, 2000);
                    }

                    function setPendingUserSignatureAction(selectionMode, selectedSignImageNumber = '') {
                        userParamsForm.dataset.selectionMode = selectionMode;
                        userParamsForm.dataset.selectedSignImageNumber = selectedSignImageNumber;
                    }

                    function triggerUserParamsPrepared(selectionMode, selectedSignImageNumber = '', skipValidation = false) {
                        if (!skipValidation && !validateIdentityFields()) {
                            return;
                        }
                        setPendingUserSignatureAction(selectionMode, selectedSignImageNumber);
                        if (selectionMode !== 'custom') {
                            document.getElementById('es-id-sign-image-base64').value = '';
                        }
                        dispatchDocumentEvent('userParamsPrepared', {form: userParamsForm});
                    }

                    function getDisplayName(userState) {
                        if (userState?.firstname && userState?.name) {
                            return `${userState.firstname} ${userState.name}`;
                        }
                        return userState?.email || '';
                    }

                    function getInitials(userState) {
                        const firstInitial = userState?.firstname ? userState.firstname.charAt(0) : '';
                        const lastInitial = userState?.name ? userState.name.charAt(0) : '';
                        const initials = `${firstInitial}${lastInitial}`.trim().toUpperCase();
                        return initials || '?';
                    }

                    function updateNavbarUser(userState) {
                        if (!userState) {
                            return;
                        }
                        const navbarDisplayName = document.getElementById('es-id-navbar-user-name');
                        if (navbarDisplayName) {
                            navbarDisplayName.textContent = getDisplayName(userState);
                        }
                        const navbarUserAvatar = document.getElementById('es-id-navbar-user-avatar');
                        if (navbarUserAvatar) {
                            navbarUserAvatar.textContent = getInitials(userState);
                        }
                        if (typeof user !== 'undefined') {
                            user.firstname = userState.firstname;
                            user.name = userState.name;
                            user.email = userState.email;
                        }
                    }

                    // Structure: fragments/signatures/editor-templates.html; state stays local.
                    function buildCarousel(carouselId, signImageIds) {
                        const fragment = cloneTemplate('es-id-signature-carousel-template');
                        const carousel = fragment.querySelector('.carousel');
                        carousel.id = carouselId;
                        carousel.dataset.bsInterval = 'false';
                        carousel.dataset.bsWrap = 'false';
                        carousel.querySelectorAll('[data-bs-slide]').forEach(button => button.dataset.bsTarget = '#' + carouselId);
                        const items = carousel.querySelector('.carousel-inner');
                        signImageIds.forEach((id, index) => {
                            const slide = cloneTemplate('es-id-signature-slide-template');
                            const item = slide.querySelector('.carousel-item');
                            item.classList.add('text-center');
                            item.classList.toggle('active', index === 0);
                            const image = slide.querySelector('img');
                            image.src = '/ws-secure/ui/signatures/' + id;
                            image.width = 250;
                            image.className = 'bg-white';
                            image.alt = modalSignaturesContainer.dataset.imageLabel;
                            item.replaceChildren(image);
                            items.append(item);
                        });
                        return fragment;
                    }

                    function buildSignatureThumbnails(signImageIds, activeIndex) {
                        const fragment = cloneTemplate('es-id-signature-carousel-template');
                        const carousel = fragment.querySelector('.carousel');
                        carousel.id = 'carouselSign2';
                        const items = carousel.querySelector('.carousel-inner');
                        carousel.querySelectorAll('[data-bs-slide]').forEach(button => {
                            button.dataset.bsTarget = '#carouselSign2';
                            button.classList.add('w-auto', 'px-2');
                        });
                        const images = [
                            {number: 999998, src: '/ws-secure/ui/signatures/default-image', label: modalSignaturesContainer.dataset.nameLabel},
                            {number: 999997, src: '/ws-secure/ui/signatures/default-paraphe', label: modalSignaturesContainer.dataset.parapheLabel},
                            ...signImageIds.map((id, number) => ({id, number, src: '/ws-secure/ui/signatures/' + id}))
                        ];
                        const stateImages = currentUserSignatureState?.signImages || [];
                        if (stateImages.length > signImageIds.length) {
                            images[0].src = 'data:image/png;base64,' + stateImages[signImageIds.length];
                        }
                        if (stateImages.length > signImageIds.length + 1) {
                            images[1].src = 'data:image/png;base64,' + stateImages[signImageIds.length + 1];
                        }
                        const availableImages = images.filter(image => image.number !== 999997
                            || (currentUserSignatureState?.firstname?.trim() && currentUserSignatureState?.name?.trim()));
                        if (selectedExistingSignImageNumber === 999997 && availableImages.length !== images.length) {
                            selectExistingSignature(null);
                        }
                        carousel.querySelectorAll('[data-bs-slide]').forEach(button => {
                            button.classList.toggle('d-none', availableImages.length <= 4);
                        });
                        availableImages.forEach((image, index) => {
                            if (index % 4 === 0) {
                                const item = document.createElement('div');
                                item.className = 'carousel-item';
                                item.classList.toggle('active', Math.floor(index / 4) === Math.floor((activeIndex + 2) / 4));
                                const group = document.createElement('div');
                                group.className = 'd-flex gap-2 px-5 py-1';
                                item.append(group);
                                items.append(item);
                            }
                            const thumbnail = cloneTemplate('es-id-signature-thumbnail-template');
                            const thumbnailImage = thumbnail.querySelector('img');
                            if (image.number === 999997) {
                                const choice = thumbnail.querySelector('.sign-with-image-btn').parentElement;
                                choice.classList.add('d-none');
                                thumbnailImage.addEventListener('load', () => choice.classList.remove('d-none'), {once: true});
                                thumbnailImage.addEventListener('error', () => {
                                    choice.remove();
                                    if (selectedExistingSignImageNumber === image.number) {
                                        selectExistingSignature(null);
                                    }
                                }, {once: true});
                            }
                            thumbnailImage.src = image.src;
                            thumbnail.querySelector('img').alt = image.label || modalSignaturesContainer.dataset.imageLabel;
                            thumbnail.querySelector('.sign-with-image-btn').dataset.signImageNumber = image.number;
                            const input = thumbnail.querySelector('input');
                            input.id = 'es-id-signature-choice-' + index;
                            input.value = image.number;
                            input.checked = selectedExistingSignImageNumber === image.number;
                            const label = thumbnail.querySelector('label');
                            label.htmlFor = input.id;
                            if (image.label) label.setAttribute('aria-label', image.label);
                            label.classList.toggle('border-primary', input.checked);
                            label.classList.toggle('bg-primary-subtle', input.checked);
                            if (image.id != null) {
                                thumbnail.querySelector('.delete-sign-btn').dataset.deleteSignId = image.id;
                            } else {
                                thumbnail.querySelector('.delete-sign-btn').remove();
                            }
                            items.lastElementChild.firstElementChild.append(thumbnail);
                        });
                        return fragment;
                    }

                    function renderModalSignatures(userState, activeIndex = 0) {
                        if (!modalSignaturesContainer) {
                            return;
                        }
                        const signImageIds = userState?.signImageIds || [];
                        if (userState) {
                            modalSignaturesContainer.replaceChildren(buildSignatureThumbnails(signImageIds, activeIndex));
                            modalSignaturesContainer.classList.remove('d-none', 'alert', 'alert-light');
                            modalSignaturesContainer.style.display = 'block';
                        } else {
                            modalSignaturesContainer.replaceChildren(cloneTemplate('es-id-signature-empty-template'));
                        }
                        const signPad = document.getElementById('es-id-sign-pad');
                        const signPadLabel = document.getElementById('es-id-sign-pad-label');
                        signPad?.classList.remove('d-none');
                        signPadLabel?.classList.remove('d-none');
                        if (signPad) {
                            signPad.style.display = 'block';
                        }
                        if (signPadLabel) {
                            signPadLabel.style.display = 'block';
                        }
                        window.userUi?.refreshSignaturePadLayout();
                        updateSaveButtonState();
                    }

                    function renderNavbarSignatures(userState) {
                        if (!navbarUserSignaturesContent) {
                            return;
                        }
                        const signImageIds = userState?.signImageIds || [];
                        navbarUserSignaturesContent.querySelectorAll('.carousel').forEach(carousel => bootstrap.Carousel.getInstance(carousel)?.dispose());
                        navbarUserSignaturesContent.replaceChildren(signImageIds.length > 0
                            ? buildCarousel('carouselSign', signImageIds)
                            : cloneTemplate('es-id-signature-empty-template'));
                    }

                    function focusModalSignatureCarousel(activeIndex = 0) {
                        const carouselElement = document.getElementById('carouselSign2');
                        if (!carouselElement || typeof bootstrap === 'undefined' || !bootstrap.Carousel) {
                            return;
                        }
                        const carousel = bootstrap.Carousel.getOrCreateInstance(carouselElement, {
                            interval: false,
                            ride: false
                        });
                        carousel.to(Math.floor((activeIndex + 2) / 4));
                    }

                    function updateLiveUserState(userState, options = {}) {
                        selectExistingSignature(null);
                        currentUserSignatureState = enrichUserState(userState);
                        const modalActiveIndex = Number.isInteger(options.modalActiveIndex) ? options.modalActiveIndex : 0;
                        updateNavbarUser(currentUserSignatureState);
                        renderModalSignatures(currentUserSignatureState, modalActiveIndex);
                        renderNavbarSignatures(currentUserSignatureState);
                        if (currentUserSignatureState?.signImageIds?.length > 0) {
                            focusModalSignatureCarousel(Math.min(modalActiveIndex, currentUserSignatureState.signImageIds.length - 1));
                        }
                    }

                    function setActionButtonsDisabled(disabled) {
                        document.querySelectorAll('#saveButton, #es-id-draw-on-mobile-btn, #es-id-erase, #es-id-reset-upload, input[name="signatureChoice"], .delete-sign-btn').forEach(button => {
                            button.disabled = disabled;
                        });
                    }

                    function resetSaveButton() {
                        setActionButtonsDisabled(false);
                        updateSaveButtonState();
                    }

                    function resetCustomSignatureInputs(forceShowPad = false) {
                        eraseButton?.click();
                        document.getElementById('es-id-sign-image-base64').value = '';
                        const signPad = document.getElementById('es-id-sign-pad');
                        const signPadLabel = document.getElementById('es-id-sign-pad-label');
                        const cropDiv = document.getElementById('es-id-crop-div');
                        const vanillaUpload = document.getElementById('es-id-vanilla-upload');
                        if (forceShowPad) {
                            if (signPad) {
                                signPad.classList.remove('d-none');
                                signPad.style.display = 'block';
                            }
                            if (signPadLabel) {
                                signPadLabel.classList.remove('d-none');
                                signPadLabel.style.display = 'block';
                            }
                        }
                        if (cropDiv) {
                            cropDiv.style.display = 'none';
                        }
                        if (vanillaUpload) {
                            vanillaUpload.value = '';
                        }
                        updateSaveButtonState();
                        clearMobilePreviewState({clearToken: true});
                    }

                    async function deleteSignature(signImageId) {
                        const deleteUrl = '/ws-secure/ui/profile/signatures/' + signImageId + (signRequestId ? ('?signRequestId=' + signRequestId) : '');
                        try {
                            const response = await fetch(deleteUrl, {
                                method: 'DELETE',
                                headers: {
                                    [csrfHeader]: csrfToken,
                                    'X-Requested-With': 'XMLHttpRequest',
                                    'Accept': 'application/json'
                                }
                            });
                            if (!response.ok) {
                                alert('Erreur lors de la suppression de la signature');
                                return;
                            }
                            resetCustomSignatureInputs(true);
                            updateLiveUserState(await response.json());
                            dispatchDocumentEvent('userSignatureDeleted', currentUserSignatureState);
                        } catch (error) {
                            console.error('Erreur:', error);
                            alert('Erreur lors de la suppression');
                        }
                    }

                    currentUserSignatureState = enrichUserState({
                        firstname: firstnameInput?.value || '',
                        name: nameInput?.value || '',
                        email: '',
                        signImageIds: [],
                        signImages: initialSignImages,
                        defaultSignImage: null
                    });

                    updateLiveUserState(currentUserSignatureState);

                    readUiMe() && hydrateModalFromUiMe(readUiMe());
                    updateSaveButtonState();
                    document.addEventListener('uiMeLoaded', ({detail}) => hydrateModalFromUiMe(detail));
                    document.addEventListener('userSignatureUpdated', ({detail}) => {
                        if (!detail) {
                            return;
                        }
                        const savedSignImageNumber = Number.parseInt(detail.savedSignImageNumber, 10);
                        updateLiveUserState(detail, {
                            modalActiveIndex: Number.isFinite(savedSignImageNumber) ? savedSignImageNumber : 0
                        });
                    });
                    addSignImageModal?.addEventListener('shown.bs.modal', () => {
                        selectExistingSignature(null);
                        const firstTab = document.querySelector('#es-id-draw-tab');
                        if (firstTab) {
                            bootstrap.Tab.getOrCreateInstance(firstTab).show();
                        }
                        resetCustomSignatureInputs();
                        renderModalSignatures(currentUserSignatureState);
                        const drawPane = document.getElementById('es-id-draw-pane');
                        if (drawPane) {
                            drawPane.classList.add('show', 'active');
                        }
                        if (window.userUi && typeof window.userUi.resetSignatureModal === 'function') {
                            window.userUi.resetSignatureModal();
                        }
                        updateSaveButtonState();
                    });
                    [drawTab, uploadTab].forEach(tab => {
                        tab?.addEventListener('shown.bs.tab', () => {
                            updateSaveButtonState();
                            if (tab.id === 'es-id-draw-tab') {
                                window.dispatchEvent(new Event('resize'));
                            }
                        });
                    });
                    [nameInput, firstnameInput].forEach(input => {
                       input?.addEventListener('input', () => {
                           autoSave();
                       });
                    });
                    saveButton.addEventListener('click', event => {
                        if (selectedExistingSignImageNumber != null) {
                            event.preventDefault();
                            event.stopImmediatePropagation();
                            triggerUserParamsPrepared('existing', selectedExistingSignImageNumber);
                        }
                    }, true);
                    saveButton.addEventListener('click', event => {
                        const signImageBase64 = document.getElementById('es-id-sign-image-base64');
                        if (`${signImageBase64?.value || ''}`.trim() === '') {
                            event.preventDefault();
                            updateSaveButtonState();
                            return;
                        }
                        setPendingUserSignatureAction('custom', '');
                    });
                    async function generateMobileSignatureLink() {
                        document.getElementById('es-id-generate-signature-qrcode-btn')?.classList.add('d-none');
                        drawOnMobileButton?.classList.remove('invisible');
                        const generation = ++mobileLinkGeneration;
                        clearMobilePreviewState({clearToken: true, force: true});
                        resetMobileSignStatus();
                        [document.getElementById('es-id-sign-request-qrcode-image')].filter(Boolean).forEach(element => {
                            element.classList.add('d-none');
                        });
                        drawOnMobileButton.disabled = true;
                        const tokenUrl = signRequestId ? `/${userType}/signrequests/${signRequestId}/generate-mobile-token` : '/user/users/mobile-sign/generate-token';
                        try {
                            const response = await fetch(tokenUrl, {
                method: 'POST',
                                headers: {
                    [document.querySelector('meta[name="_csrf_header"]').content]: document.querySelector('meta[name="_csrf"]').content,
                                    'X-Requested-With': 'XMLHttpRequest',
                                    Accept: "application/json"
                                }
                            });
                            if (!response.ok) {
                                throw new Error(`HTTP ${response.status}`);
                            }
                            const payload = await response.json();
                            if (generation !== mobileLinkGeneration) {
                                return;
                            }
                            if (payload && payload.qrcodeUrl && payload.token) {
                                currentMobileToken = payload.token;
                                [document.getElementById('es-id-sign-request-qrcode-image')].filter(Boolean).forEach(element => {
                                    element.setAttribute('src', payload.qrcodeUrl);
                                    element.classList.remove('d-none');
                                });
                                startMobileSignaturePolling();
                                pollMobileTokenStatus();
                            } else {
                                showMobileSignStatus(userParamsForm.dataset.mobileLinkError, 'danger');
                            }
                        } catch (error) {
                            showMobileSignStatus(userParamsForm.dataset.mobileLinkError, 'danger');
                        } finally {
                            drawOnMobileButton.disabled = false;
                        }
                    }
                    drawOnMobileButton?.addEventListener('click', generateMobileSignatureLink);
                    document.getElementById('es-id-generate-signature-qrcode-btn')?.addEventListener('click', generateMobileSignatureLink);
                    userParamsForm.addEventListener('submit', e => e.preventDefault());
                    document.getElementById('es-id-sign-image-base64')?.addEventListener('input', event => {
                        if (!mobilePreviewApplied || !mobilePreviewSignatureBase64 || mobilePreviewSource === 'photo') {
                            updateSaveButtonState();
                            return;
                        }
                        if ((event.target.value || '') !== mobilePreviewSignatureBase64) {
                            clearMobilePreviewState();
                        }
                        updateSaveButtonState();
                    });
                    document.getElementById('es-id-sign-image-base64')?.addEventListener('change', event => {
                        if (!mobilePreviewApplied || !mobilePreviewSignatureBase64 || mobilePreviewSource === 'photo') {
                            updateSaveButtonState();
                            return;
                        }
                        if ((event.target.value || '') !== mobilePreviewSignatureBase64) {
                            clearMobilePreviewState();
                        }
                        updateSaveButtonState();
                    });
                    eraseButton?.addEventListener('click', () => {
                        mobileLinkGeneration++;
                        selectExistingSignature(null);
                        clearMobilePreviewState({force: true});
                        if (currentMobileToken) {
                            startMobileSignaturePolling();
                        }
                    });
                    addSignImageModal?.addEventListener('hidden.bs.modal', () => {
                        selectExistingSignature(null);
                        mobileLinkGeneration++;
                        clearMobilePreviewState({clearToken: true, force: true});
                        resetMobileSignStatus();
                    });
                    modalSignaturesContainer?.addEventListener('change', event => {
                        if (event.target.matches('input[name="signatureChoice"]')) {
                            bootstrap.Tab.getOrCreateInstance(drawTab).show();
                            clearMobilePreviewState({force: true});
                            if (currentMobileToken) {
                                startMobileSignaturePolling();
                            }
                            selectExistingSignature(Number.parseInt(event.target.value, 10));
                        }
                    });
                    [uploadTab].forEach(tab => tab?.addEventListener('shown.bs.tab', () => {
                        selectExistingSignature(null);
                    }));
                    modalSignaturesContainer?.addEventListener('click', async event => {
                        if (event.target.matches('input[name="signatureChoice"]')
                            && Number.parseInt(event.target.value, 10) === selectedExistingSignImageNumber) {
                            event.preventDefault();
                            window.setTimeout(() => selectExistingSignature(null), 0);
                            return;
                        }
                        const signButton = event.target.closest('.sign-with-image-btn');
                        if (signButton && Number.parseInt(signButton.dataset.signImageNumber, 10) === selectedExistingSignImageNumber) {
                            event.preventDefault();
                            selectExistingSignature(null);
                            return;
                        }
                        const deleteButton = event.target.closest('.delete-sign-btn');
                        if (deleteButton) {
                            event.preventDefault();
                            if (confirm('Êtes-vous sûr de vouloir supprimer cette signature ?')) {
                                await deleteSignature(deleteButton.getAttribute('data-delete-sign-id'));
                            }
                            return;
                        }
                    });

                    document.addEventListener('userParamsPrepared', async function(e) {
                        if (e.detail?.form !== userParamsForm) {
                            return;
                        }

                        const formData = new FormData(userParamsForm);
                        const submitUrl = '/ws-secure/ui/profile';
                        const hasCustomImagePayload = `${formData.get('signImageBase64') || ''}`.trim() !== '';
                        if (signRequestId) {
                            formData.append('signRequestId', signRequestId);
                        }

                        setActionButtonsDisabled(true);
                        saveButton.replaceChildren(cloneTemplate('es-id-saving-template'));

                        try {
                            const response = await fetch(submitUrl, {
                                method: 'POST',
                                headers: {
                                    [csrfHeader]: csrfToken,
                                    'X-Requested-With': 'XMLHttpRequest',
                                    'Accept': 'application/json'
                                },
                                body: formData
                            });
                            if (response.ok) {
                                const userState = await response.json();
                                const selectionMode = userParamsForm.dataset.selectionMode || 'custom';
                                const isSelectionAction = selectionMode === 'existing';
                                let selectedSignImageNumber = null;
                                if (selectionMode === 'existing') {
                                    updateLiveUserState(userState);
                                    selectedSignImageNumber = parseInt(userParamsForm.dataset.selectedSignImageNumber, 10);
                                } else {
                                    const lastImageIndex = hasCustomImagePayload && userState?.signImageIds?.length > 0 ? userState.signImageIds.length - 1 : 0;
                                    resetCustomSignatureInputs(true);
                                    updateLiveUserState(userState, {
                                        modalActiveIndex: lastImageIndex
                                    });
                                    if (hasCustomImagePayload && userState?.signImageIds?.length > 0) {
                                        triggerUserParamsPrepared('existing', userState.signImageIds.length - 1, true);
                                    }
                                }
                                resetSaveButton();
                                if (!isSelectionAction) {
                                    dispatchDocumentEvent('resetUserSignatureModal', {
                                        form: userParamsForm
                                    });
                                }
                                dispatchDocumentEvent('userSignatureUpdated', currentUserSignatureState);
                                if (isSelectionAction) {
                                    dispatchDocumentEvent('userSignatureSelected', {
                                        ...currentUserSignatureState,
                                        selectedSignImageNumber
                                    });
                                    const modal = bootstrap.Modal.getInstance(addSignImageModal);
                                    if (modal) {
                                        modal.hide();
                                    }
                                }
                            } else {
                                alert('Erreur lors de l\'enregistrement');
                                resetSaveButton();
                            }
                        } catch (error) {
                            console.error('Erreur:', error);
                            alert('Erreur de connexion');
                            resetSaveButton();
                        }
                    });
}
