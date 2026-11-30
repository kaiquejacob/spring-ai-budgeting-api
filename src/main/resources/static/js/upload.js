import {
    clearError,
    dom,
    errorMessage,
    showError,
    updateControls
} from "./dom.js";
import { state } from "./state.js";

export function updateAttachmentPreview() {
    const preview = dom.recordingPreview;
    if (preview.hasAttribute("src") && !state.selectedAttachment?.recorded) {
        URL.revokeObjectURL(preview.src);
        preview.removeAttribute("src");
        preview.load();
        preview.hidden = true;
    }
    dom.removeAttachmentButton.setAttribute("aria-label",
        state.selectedAttachment?.recorded ? "Descartar gravação" : "Remover arquivo anexado");
    dom.removeAttachmentButton.title = dom.removeAttachmentButton.getAttribute("aria-label");
    dom.attachmentPreview.hidden = state.selectedAttachment === null;
    dom.attachmentName.textContent =
        state.selectedAttachment?.file.name || "";
}

export function validateFile(file, kind) {
    if (file.size === 0) {
        throw new Error("O arquivo selecionado está vazio.");
    }

    if (file.size > 9 * 1024 * 1024) {
        throw new Error("Selecione um arquivo de até 9 MB.");
    }

    if (kind === "receipt") {
        const validExtension = /\.(jpe?g|png)$/i.test(file.name);

        const validMime =
            !file.type ||
            file.type === "image/jpeg" ||
            file.type === "image/png";

        if (!validExtension || !validMime) {
            throw new Error("Selecione uma imagem JPG ou PNG.");
        }
    } else {
        const extension = file.name.split(".").pop().toLowerCase();
        const mime = file.type.split(";")[0].trim();
        const invalidWebm = extension === "webm" && mime &&
            !["audio/webm", "video/webm", "application/octet-stream"].includes(mime);
        if (!/\.(mp3|m4a|wav|webm)$/i.test(file.name) || invalidWebm) {
            throw new Error("Selecione um áudio MP3, M4A, WAV ou WebM.");
        }
    }
}

export function triggerUpload(button) {
    if (
        state.busy || state.recording || state.pendingProposal ||
        state.pendingDraft || state.selectedAttachment
    ) {
        return;
    }

    const kind = button.dataset.uploadTrigger;
    dom.fileInputs[kind].click();
}

export function handleFileSelection(kind, fileInput) {
    const file = fileInput.files?.[0];

    fileInput.value = "";

    if (
        !file || state.busy || state.recording || state.pendingProposal ||
        state.pendingDraft || state.selectedAttachment
    ) {
        return;
    }

    try {
        validateFile(file, kind);
        state.selectedAttachment = { file, kind };
        updateAttachmentPreview();
        clearError();
        updateControls();
    } catch (error) {
        showError(errorMessage(error));
    }
}

export function removeAttachment() {
    if (state.busy || state.selectedAttachment === null) {
        return;
    }

    state.selectedAttachment = null;
    updateAttachmentPreview();
    updateControls();
}
