/* Ngăn lịch sử và hộp "cuộc trò chuyện mới" của chat_main.jsp / chat_session.jsp (fragment chat_history.jspf). Cần ui.js. */
var drawer = document.getElementById('historyDrawer');
var historyUrl = drawer.dataset.ctx + '/SessionController';
var historyGuard = UI.createGuard();
var byId = function (id) {
    return document.getElementById(id);
};

function toggleCreateModal(open) {
    byId('createSessionModal').classList.toggle('hidden', !open);
}

function toggleHistoryDrawer(open) {
    var panel = byId('historyPanel');
    if (open) {
        drawer.classList.remove('hidden');
        setTimeout(function () {
            panel.classList.remove('translate-x-full');
        }, 10);
    } else {
        panel.classList.add('translate-x-full');
        setTimeout(function () {
            drawer.classList.add('hidden');
        }, 300);
    }
}

function selectHistorySession(id) {
    window.location.href = historyUrl + '?action=viewSession&sessionId=' + id;
}

function filterSessions() {
    var needle = byId('searchSessionInput').value.toLowerCase();
    var rows = document.querySelectorAll('.session-row');
    var shown = 0;
    rows.forEach(function (row) {
        var match = row.getAttribute('data-name').indexOf(needle) >= 0;
        row.classList.toggle('hidden', !match);
        row.classList.toggle('flex', match);
        shown += match ? 1 : 0;
    });
    byId('historyNoMatch').classList.toggle('hidden', rows.length === 0 || shown > 0);
}

function showEdit(id, editing) {
    byId('display-area-' + id).classList.toggle('hidden', editing);
    byId('action-area-' + id).classList.toggle('group-hover:flex', !editing);
    byId('action-area-' + id).classList.toggle('group-focus-within:flex', !editing);
    byId('edit-area-' + id).classList.toggle('hidden', !editing);
    byId('edit-area-' + id).classList.toggle('flex', editing);
}

function startEditSession(id) {
    showEdit(id, true);
    var input = byId('edit-input-' + id);
    input.focus();
    input.setSelectionRange(input.value.length, input.value.length);
}

function cancelEditSession(id) {
    showEdit(id, false);
}

function handleBlurEdit(id) {
    setTimeout(function () {
        if (!byId('edit-area-' + id).contains(document.activeElement)) {
            cancelEditSession(id);
        }
    }, 150);
}

function handleKeyEdit(event, id) {
    if (event.key !== 'Enter' && event.key !== 'Escape') {
        return;
    }
    // Esc ở đây chỉ hủy việc đổi tên, không đóng cả ngăn lịch sử (dialog.js bỏ qua phím đã xử lý).
    event.preventDefault();
    if (event.key === 'Enter') {
        confirmEditSession(id);
    } else {
        cancelEditSession(id);
        byId('rename-btn-' + id).focus();
    }
}

function confirmEditSession(id) {
    var name = byId('edit-input-' + id).value.trim();
    if (!name) {
        cancelEditSession(id);
        return;
    }
    historyGuard.run('rename-' + id, function () {
        return UI.postJson(historyUrl + '?action=updateSessionName', {sessionId: id, sessionNewName: name}, 15000).then(function (data) {
            if (!data.ok) {
                alert(data.message);
                byId('edit-input-' + id).focus(); // giữ ô đang sửa và nội dung đã gõ
                return;
            }
            byId('title-text-' + id).textContent = name;
            var row = byId('display-area-' + id).closest('.session-row');
            row.setAttribute('data-name', name.toLowerCase());
            // Tên mới cũng phải có trên các nút của hàng và trong câu hỏi trước khi xóa.
            row.querySelector('[data-pin]').setAttribute('aria-label', 'Ghim ' + name);
            byId('rename-btn-' + id).setAttribute('aria-label', 'Đổi tên ' + name);
            var remove = row.querySelector('button[data-name]');
            remove.setAttribute('aria-label', 'Xóa ' + name);
            remove.setAttribute('data-name', name);
            if (String(id) === drawer.dataset.current) {
                byId('currentSessionTitle').textContent = name;
            }
            cancelEditSession(id);
            byId('rename-btn-' + id).focus();
        });
    });
}

function deleteSession(id, name) {
    if (!confirm("Tất cả dữ liệu của cuộc trò chuyện '" + name + "' sẽ bị xóa vĩnh viễn. Bạn có chắc chắn không?")) {
        return;
    }
    historyGuard.run('delete-' + id, function () {
        return UI.postJson(historyUrl + '?action=deleteSession', {sessionId: id, sessionName: name}, 15000).then(function (data) {
            if (!data.ok) {
                alert(data.message);
            } else if (String(id) === drawer.dataset.current) {
                window.location.href = historyUrl + '?action=chatMain';
            } else {
                window.location.reload();
            }
        });
    });
}

function togglePinSession(id, button) {
    var pinned = button.getAttribute('aria-pressed') !== 'true';
    historyGuard.run('pin-' + id, function () {
        return UI.postJson(historyUrl + '?action=pinSession', {sessionId: id, isPinned: pinned}, 15000).then(function (data) {
            if (!data.ok) {
                alert(data.message);
                return;
            }
            var icon = button.querySelector('svg');
            icon.setAttribute('fill', pinned ? 'currentColor' : 'none');
            icon.classList.toggle('text-yellow-400', pinned);
            button.setAttribute('aria-pressed', String(pinned));
            button.setAttribute('title', pinned ? 'Bỏ ghim' : 'Ghim');
            byId('pin-badge-' + id).classList.toggle('hidden', !pinned);
            byId('pin-badge-' + id).classList.toggle('inline-flex', pinned);

            var row = button.closest('.session-row');
            var list = byId('historyItemsContainer');
            var others = Array.prototype.filter.call(list.querySelectorAll('[data-pin][aria-pressed="true"]'),
                    function (b) { return b !== button; });
            if (pinned || others.length === 0) {
                list.prepend(row);
            } else {
                others[others.length - 1].closest('.session-row').after(row);
            }
            // Di chuyển hàng làm mất focus, các nút lại ẩn: focus vào hàng (luôn hiện) trước để nút hiện ra.
            byId('display-area-' + id).focus();
            button.focus();
        });
    });
}
