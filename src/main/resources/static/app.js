const state = {
  documents: [],
  selectedDocument: null,
  socket: null,
  connected: false,
  version: 0,
  users: [],
  cursors: {},
  lastClientVersion: null,
  lastServerVersion: null,
  lastOperation: null,
};

const els = {};

function bindElements() {
  els.connectionState = document.getElementById('connectionState');
  els.activeDocState = document.getElementById('activeDocState');
  els.createDocForm = document.getElementById('createDocForm');
  els.docTitle = document.getElementById('docTitle');
  els.docContent = document.getElementById('docContent');
  els.docsList = document.getElementById('docsList');
  els.refreshDocsBtn = document.getElementById('refreshDocsBtn');
  els.documentId = document.getElementById('documentId');
  els.userId = document.getElementById('userId');
  els.username = document.getElementById('username');
  els.joinBtn = document.getElementById('joinBtn');
  els.loadBtn = document.getElementById('loadBtn');
  els.leaveBtn = document.getElementById('leaveBtn');
  els.editor = document.getElementById('editor');
  els.insertPos = document.getElementById('insertPos');
  els.insertText = document.getElementById('insertText');
  els.deletePos = document.getElementById('deletePos');
  els.deleteLength = document.getElementById('deleteLength');
  els.sendInsertBtn = document.getElementById('sendInsertBtn');
  els.sendDeleteBtn = document.getElementById('sendDeleteBtn');
  els.sendCursorBtn = document.getElementById('sendCursorBtn');
  els.saveBtn = document.getElementById('saveBtn');
  els.clearLogBtn = document.getElementById('clearLogBtn');
  els.log = document.getElementById('log');
  els.localVersion = document.getElementById('localVersion');
  els.lastClientVersion = document.getElementById('lastClientVersion');
  els.lastServerVersion = document.getElementById('lastServerVersion');
  els.activeUsersCount = document.getElementById('activeUsersCount');
  els.lastOperation = document.getElementById('lastOperation');
  els.cursorMap = document.getElementById('cursorMap');
  els.inboundMessage = document.getElementById('inboundMessage');
  els.outboundMessage = document.getElementById('outboundMessage');
}

function renderInspector() {
  els.localVersion.textContent = String(state.version);
  els.lastClientVersion.textContent = state.lastClientVersion == null ? '-' : String(state.lastClientVersion);
  els.lastServerVersion.textContent = state.lastServerVersion == null ? '-' : String(state.lastServerVersion);
  els.activeUsersCount.textContent = String(state.users.length);

  if (state.lastOperation) {
    els.lastOperation.textContent = JSON.stringify(state.lastOperation);
  } else {
    els.lastOperation.textContent = 'No operation yet';
  }

  const cursorEntries = Object.entries(state.cursors);
  if (!cursorEntries.length) {
    els.cursorMap.textContent = 'No cursor updates yet';
  } else {
    const lines = cursorEntries.map(([userId, position]) => `${userId}: ${position}`);
    els.cursorMap.textContent = lines.join('\n');
  }
}

function setMessageInspector(direction, payload) {
  const pretty = JSON.stringify(payload, null, 2);
  if (direction === 'in') {
    els.inboundMessage.textContent = pretty;
  } else {
    els.outboundMessage.textContent = pretty;
  }
}

function log(message, kind = 'info') {
  const entry = document.createElement('div');
  entry.className = 'log-entry';
  entry.innerHTML = `<strong>${new Date().toLocaleTimeString()}${kind === 'error' ? ' • error' : ''}</strong><br>${escapeHtml(message)}`;
  els.log.prepend(entry);
}

function escapeHtml(value) {
  return String(value)
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

function setConnectionState(connected) {
  state.connected = connected;
  els.connectionState.textContent = connected ? 'Connected' : 'Disconnected';
  els.connectionState.style.background = connected ? 'rgba(126,240,177,0.16)' : 'rgba(110,231,255,0.14)';
}

function setActiveDocument(doc) {
  state.selectedDocument = doc;
  if (doc) {
    els.documentId.value = doc.id;
    els.activeDocState.textContent = `${doc.title} • v${doc.version}`;
    els.editor.value = doc.content;
    els.editor.disabled = false;
    els.joinBtn.disabled = false;
    els.loadBtn.disabled = false;
    els.leaveBtn.disabled = false;
    els.sendInsertBtn.disabled = false;
    els.sendDeleteBtn.disabled = false;
    els.sendCursorBtn.disabled = false;
    els.saveBtn.disabled = false;
    state.version = doc.version || 0;
    state.lastServerVersion = doc.version || 0;
    state.lastClientVersion = null;
    state.lastOperation = null;
    state.users = [];
    state.cursors = {};
  } else {
    els.documentId.value = '';
    els.activeDocState.textContent = 'No document selected';
    els.editor.value = '';
    els.editor.disabled = true;
    els.joinBtn.disabled = true;
    els.loadBtn.disabled = true;
    els.leaveBtn.disabled = true;
    els.sendInsertBtn.disabled = true;
    els.sendDeleteBtn.disabled = true;
    els.sendCursorBtn.disabled = true;
    els.saveBtn.disabled = true;
    state.version = 0;
    state.lastServerVersion = null;
    state.lastClientVersion = null;
    state.lastOperation = null;
    state.users = [];
    state.cursors = {};
  }
  renderInspector();
}

async function loadDocuments() {
  const response = await fetch('/api/documents');
  if (!response.ok) {
    throw new Error(`Failed to load documents (${response.status})`);
  }
  state.documents = await response.json();
  renderDocuments();
}

function renderDocuments() {
  els.docsList.innerHTML = '';

  if (!state.documents.length) {
    els.docsList.innerHTML = '<div class="log-entry">No documents yet. Create one to start collaborating.</div>';
    return;
  }

  for (const doc of state.documents) {
    const item = document.createElement('div');
    item.className = 'doc-item';
    item.innerHTML = `
      <div>
        <strong>${escapeHtml(doc.title)}</strong>
        <span>${escapeHtml(doc.id)}</span>
      </div>
      <button class="secondary" type="button">Open</button>
    `;
    item.querySelector('button').addEventListener('click', () => openDocument(doc.id));
    els.docsList.appendChild(item);
  }
}

async function openDocument(documentId) {
  const response = await fetch(`/api/documents/${documentId}`);
  if (!response.ok) {
    throw new Error(`Document ${documentId} not found`);
  }
  const doc = await response.json();
  setActiveDocument(doc);
  log(`Loaded document ${doc.title} (${doc.id})`);
}

function closeSocket() {
  if (state.socket) {
    try {
      state.socket.close(1000, 'leaving session');
    } catch (_) {
      // ignore
    }
    state.socket = null;
  }
  setConnectionState(false);
}

function connectSocket() {
  if (!state.selectedDocument) {
    log('Choose a document first.', 'error');
    return;
  }

  closeSocket();
  const wsProtocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
  const socket = new WebSocket(`${wsProtocol}//${window.location.host}/ws`);
  state.socket = socket;

  socket.addEventListener('open', () => {
    setConnectionState(true);
    log(`WebSocket connected for ${state.selectedDocument.id}`);
    sendMessage({
      type: 'JOIN',
      documentId: state.selectedDocument.id,
      userId: els.userId.value.trim(),
      username: els.username.value.trim(),
    });
  });

  socket.addEventListener('message', (event) => {
    try {
      const payload = JSON.parse(event.data);
      setMessageInspector('in', payload);
      handleServerMessage(payload);
    } catch (error) {
      log(`Invalid websocket payload: ${event.data}`, 'error');
    }
  });

  socket.addEventListener('close', () => {
    setConnectionState(false);
    log('WebSocket disconnected');
  });

  socket.addEventListener('error', () => {
    log('WebSocket error', 'error');
  });
}

function handleServerMessage(message) {
  switch (message.type) {
    case 'INIT':
      els.editor.value = message.content ?? '';
      state.version = message.version ?? 0;
      state.lastServerVersion = message.version ?? 0;
      state.users = Array.isArray(message.users) ? message.users : [];
      state.cursors = {};
      log(`INIT received. Version ${state.version}. Active users: ${(message.users || []).length}`);
      renderInspector();
      break;
    case 'USER_JOINED':
      state.users = state.users.filter((user) => user.userId !== message.userId);
      state.users.push({ userId: message.userId, username: message.username });
      log(`${message.username} joined the session.`);
      renderInspector();
      break;
    case 'USER_LEFT':
      state.users = state.users.filter((user) => user.userId !== message.userId);
      delete state.cursors[message.userId];
      log(`${message.username} left the session.`);
      renderInspector();
      break;
    case 'OPERATION':
      applyOperation(message.operation);
      state.version = message.serverVersion ?? state.version;
      state.lastServerVersion = message.serverVersion ?? state.lastServerVersion;
      state.lastOperation = message.operation || null;
      log(`Operation from ${message.username}: ${JSON.stringify(message.operation)}`);
      renderInspector();
      break;
    case 'CURSOR':
      state.cursors[message.userId] = message.position;
      log(`Cursor update from ${message.username}: position ${message.position}`);
      renderInspector();
      break;
    case 'ERROR':
      log(message.message || 'Unknown error', 'error');
      renderInspector();
      break;
    default:
      log(`Server message: ${JSON.stringify(message)}`);
      renderInspector();
  }
}

function applyOperation(operation) {
  if (!operation || !operation.type) {
    return;
  }

  const current = els.editor.value;
  const position = clamp(operation.position ?? 0, 0, current.length);

  if (operation.type === 'insert') {
    const text = operation.text ?? '';
    els.editor.value = `${current.slice(0, position)}${text}${current.slice(position)}`;
    return;
  }

  if (operation.type === 'delete') {
    const length = Math.max(0, operation.length ?? 0);
    els.editor.value = `${current.slice(0, position)}${current.slice(position + length)}`;
  }
}

function clamp(value, min, max) {
  return Math.max(min, Math.min(max, value));
}

function sendMessage(payload) {
  if (!state.socket || state.socket.readyState !== WebSocket.OPEN) {
    log('WebSocket is not connected.', 'error');
    return;
  }
  setMessageInspector('out', payload);
  state.socket.send(JSON.stringify(payload));
}

function sendInsert() {
  if (!state.selectedDocument) return;
  state.lastClientVersion = state.version;
  sendMessage({
    type: 'OPERATION',
    documentId: state.selectedDocument.id,
    userId: els.userId.value.trim(),
    clientVersion: state.version,
    operation: {
      type: 'insert',
      position: Number(els.insertPos.value || 0),
      text: els.insertText.value || '',
    },
  });
  renderInspector();
}

function sendDelete() {
  if (!state.selectedDocument) return;
  state.lastClientVersion = state.version;
  sendMessage({
    type: 'OPERATION',
    documentId: state.selectedDocument.id,
    userId: els.userId.value.trim(),
    clientVersion: state.version,
    operation: {
      type: 'delete',
      position: Number(els.deletePos.value || 0),
      length: Number(els.deleteLength.value || 1),
    },
  });
  renderInspector();
}

function sendCursor() {
  if (!state.selectedDocument) return;
  state.lastClientVersion = state.version;
  sendMessage({
    type: 'CURSOR',
    documentId: state.selectedDocument.id,
    userId: els.userId.value.trim(),
    position: Number(els.editor.selectionStart ?? 0),
  });
  renderInspector();
}

async function saveSnapshot() {
  if (!state.selectedDocument) return;

  const response = await fetch(`/api/documents/${state.selectedDocument.id}`);
  if (!response.ok) {
    throw new Error('Failed to reload document state');
  }
  const doc = await response.json();
  state.version = doc.version;
  state.lastServerVersion = doc.version;
  els.editor.value = doc.content;
  els.activeDocState.textContent = `${doc.title} • v${doc.version}`;
  log(`Snapshot refreshed to version ${doc.version}`);
  renderInspector();
}

function leaveSession() {
  if (state.socket && state.socket.readyState === WebSocket.OPEN) {
    sendMessage({
      type: 'LEAVE',
      documentId: state.selectedDocument.id,
      userId: els.userId.value.trim(),
    });
  }
  closeSocket();
}

async function createDocument(event) {
  event.preventDefault();
  const response = await fetch('/api/documents', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      title: els.docTitle.value.trim(),
      content: els.docContent.value,
    }),
  });

  if (!response.ok) {
    throw new Error(`Create failed (${response.status})`);
  }

  const doc = await response.json();
  log(`Created document ${doc.title} (${doc.id})`);
  els.docTitle.value = '';
  els.docContent.value = '';
  await loadDocuments();
  await openDocument(doc.id);
}

function wireEvents() {
  els.createDocForm.addEventListener('submit', (event) => {
    createDocument(event).catch((error) => log(error.message, 'error'));
  });

  els.refreshDocsBtn.addEventListener('click', () => {
    loadDocuments().catch((error) => log(error.message, 'error'));
  });

  els.joinBtn.addEventListener('click', () => connectSocket());
  els.loadBtn.addEventListener('click', () => {
    if (state.selectedDocument) {
      openDocument(state.selectedDocument.id).catch((error) => log(error.message, 'error'));
    }
  });
  els.leaveBtn.addEventListener('click', () => leaveSession());
  els.sendInsertBtn.addEventListener('click', () => sendInsert());
  els.sendDeleteBtn.addEventListener('click', () => sendDelete());
  els.sendCursorBtn.addEventListener('click', () => sendCursor());
  els.saveBtn.addEventListener('click', () => {
    saveSnapshot().catch((error) => log(error.message, 'error'));
  });
  els.clearLogBtn.addEventListener('click', () => {
    els.log.innerHTML = '';
  });

  els.editor.addEventListener('input', () => {
    if (!state.selectedDocument) return;
    els.insertPos.value = els.editor.selectionStart ?? 0;
    els.deletePos.value = els.editor.selectionStart ?? 0;
  });
}

async function boot() {
  bindElements();
  wireEvents();
  setConnectionState(false);
  setActiveDocument(null);
  renderInspector();

  try {
    await loadDocuments();
    log('Frontend ready. Create a document or select one to join a session.');
  } catch (error) {
    log(error.message, 'error');
  }
}

window.addEventListener('DOMContentLoaded', boot);
