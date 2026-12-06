import NotificationCenter from "../ui/NotificationCenter.js?version=@resource.version@";

const snackbar = document.getElementById("es-id-snackbar");
const type = snackbar?.dataset.messageType || "";
const text = snackbar?.dataset.messageText || "";
const backendMessage = type || text ? {type: type || "info", text} : null;

new NotificationCenter(backendMessage);
