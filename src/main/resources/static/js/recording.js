import { clearError, dom, showError, updateControls } from "./dom.js";
import { state } from "./state.js";
import { updateAttachmentPreview, validateFile } from "./upload.js";

const durationLimit = 60_000;
const formats = [
    "audio/webm;codecs=opus", "audio/webm", "audio/mp4", "audio/wav", "audio/mpeg"
];
const extensions = {
    "audio/webm": "webm", "video/webm": "webm",
    "audio/mp4": "m4a", "audio/wav": "wav", "audio/mpeg": "mp3"
};
const unsupportedFormat = "O navegador não grava em um formato aceito. Use Anexar áudio.";

const controls = document.querySelector("#recording-controls");
const status = document.querySelector("#recording-status");
const clock = document.querySelector("#recording-time");
const stopButton = document.querySelector("#stop-recording");
const cancelButton = document.querySelector("#cancel-recording");

function renderControls() {
    const phase = state.recording?.phase;
    controls.hidden = !phase;
    status.textContent = {
        permission: "Aguardando o microfone…",
        recording: "Gravando",
        stopping: "Preparando gravação…"
    }[phase] ?? "";
    clock.hidden = phase !== "recording";
    stopButton.hidden = phase !== "recording";
    updateControls();
}

function releaseStream(stream) {
    stream?.getTracks().forEach(track => track.stop());
}

function releaseCapture(capture) {
    clearInterval(capture.clock);
    clearTimeout(capture.deadline);
    releaseStream(capture.stream);
}

export function cancelRecording() {
    const capture = state.recording;
    if (!capture) return;

    state.recording = null;
    if (capture.recorder && capture.recorder.state !== "inactive") {
        capture.recorder.stop();
    }
    releaseCapture(capture);
    renderControls();
}

function stopRecording() {
    const capture = state.recording;
    if (capture?.phase !== "recording") return;

    capture.phase = "stopping";
    if (capture.recorder.state !== "inactive") capture.recorder.stop();
    releaseCapture(capture);
    renderControls();
}

function finishRecording(capture) {
    if (state.recording !== capture) return;

    cancelRecording();
    try {
        if (!capture.chunks.length) throw new Error("A gravação está vazia. Grave novamente.");
        const mime = capture.chunks[0].type || capture.recorder.mimeType;
        const extension = extensions[mime.split(";")[0].toLowerCase().trim()];
        if (!extension) throw new Error(unsupportedFormat);

        const file = new File(capture.chunks, `gravacao.${extension}`, { type: mime });
        validateFile(file, "audio");
        dom.recordingPreview.src = URL.createObjectURL(file);
        dom.recordingPreview.hidden = false;
        state.selectedAttachment = { file, kind: "audio", recorded: true };
        updateAttachmentPreview();
        updateControls();
        dom.recordingPreview.focus();
    } catch (error) {
        showError(error.message);
        dom.recordButton.focus();
    }
}

function microphoneError(error) {
    if (["NotAllowedError", "PermissionDeniedError"].includes(error.name)) {
        return "Permissão para o microfone negada. Você pode usar Anexar áudio.";
    }
    if (["NotFoundError", "NotReadableError", "AbortError"].includes(error.name)) {
        return "Microfone indisponível. Verifique o dispositivo ou use Anexar áudio.";
    }
    return "Não foi possível gravar neste navegador. Use Anexar áudio.";
}

async function startRecording() {
    const account = state.accountSession;
    if (!account || dom.workspace.hidden || dom.recordButton.disabled) return;

    clearError();
    if (!window.isSecureContext || !navigator.mediaDevices?.getUserMedia || !window.MediaRecorder?.isTypeSupported) {
        showError("A gravação requer um navegador compatível em um contexto seguro. Use Anexar áudio.");
        return;
    }
    const mimeType = formats.find(type => MediaRecorder.isTypeSupported(type));
    if (!mimeType) {
        showError(unsupportedFormat);
        return;
    }

    const capture = { phase: "permission", chunks: [] };
    state.recording = capture;
    renderControls();
    cancelButton.focus();
    try {
        const stream = await navigator.mediaDevices.getUserMedia({ audio: true, video: false });
        if (state.recording !== capture || state.accountSession !== account || dom.workspace.hidden) {
            releaseStream(stream);
            if (state.recording === capture) cancelRecording();
            return;
        }

        capture.stream = stream;
        const recorder = new MediaRecorder(stream, { mimeType });
        capture.recorder = recorder;
        recorder.addEventListener("dataavailable", event => {
            if (state.recording === capture && event.data.size) capture.chunks.push(event.data);
        });
        recorder.addEventListener("stop", () => finishRecording(capture));
        recorder.addEventListener("error", () => {
            if (state.recording !== capture) return;
            cancelRecording();
            showError("A gravação foi interrompida. Tente novamente ou use Anexar áudio.");
            dom.recordButton.focus();
        });

        recorder.start();
        capture.phase = "recording";
        const startedAt = performance.now();
        clock.textContent = "0:00";
        capture.clock = setInterval(() => {
            const elapsed = Math.min(60, Math.floor((performance.now() - startedAt) / 1000));
            clock.textContent = elapsed === 60 ? "1:00" : `0:${String(elapsed).padStart(2, "0")}`;
        }, 250);
        capture.deadline = setTimeout(stopRecording, durationLimit);
        renderControls();
        stopButton.focus();
    } catch (error) {
        if (state.recording !== capture) return;
        cancelRecording();
        showError(microphoneError(error));
        dom.recordButton.focus();
    }
}

export function initializeRecording() {
    dom.recordButton.addEventListener("click", startRecording);
    stopButton.addEventListener("click", stopRecording);
    cancelButton.addEventListener("click", () => {
        cancelRecording();
        dom.recordButton.focus();
    });
    window.addEventListener("pagehide", cancelRecording);
}
