/* Trạng thái request dùng chung (checklist §01). Chạy trong trình duyệt (window.UI) và trong `node --test`. */
(function (root) {
    'use strict';

    var MSG = {
        offline: 'Không thể kết nối máy chủ. Vui lòng thử lại.',
        timeout: 'Máy chủ phản hồi quá chậm. Chưa rõ thao tác đã được thực hiện hay chưa, hãy tải lại trang để kiểm tra.'
    };

    function createGuard() {
        var busy = Object.create(null);
        return {
            run: function (key, work) {
                if (busy[key]) {
                    return Promise.resolve(undefined);
                }
                busy[key] = true;
                return new Promise(function (resolve) {
                    resolve(work());
                }).then(function (value) {
                    delete busy[key];
                    return value;
                }, function (error) {
                    delete busy[key];
                    throw error;
                });
            }
        };
    }

    function fetchWithDeadline(url, options, ms, fetchImpl) {
        var controller = new AbortController();
        var timedOut = false;
        var timer = setTimeout(function () {
            timedOut = true;
            controller.abort();
        }, ms);
        var init = Object.assign({}, options, {signal: controller.signal});
        // fetch được đọc lúc gọi để vẫn đi qua bản csrf.js đã bọc.
        return (fetchImpl || root.fetch)(url, init).then(function (res) {
            return res.text().then(function (body) {
                clearTimeout(timer);
                return {ok: res.ok, status: res.status, headers: res.headers, body: body};
            });
        }).catch(function (error) {
            clearTimeout(timer);
            if (timedOut) {
                var timeout = new Error('timeout');
                timeout.name = 'TimeoutError';
                throw timeout;
            }
            throw error;
        });
    }

    function envelope(body) {
        try {
            var data = JSON.parse(body);
            return data && typeof data.ok === 'boolean' ? data : null;
        } catch (e) {
            return null;
        }
    }

    function postJson(url, params, ms, fetchImpl) {
        var options = {
            method: 'POST',
            headers: {'Content-Type': 'application/x-www-form-urlencoded'},
            body: new URLSearchParams(params).toString()
        };
        return fetchWithDeadline(url, options, ms, fetchImpl).then(function (res) {
            return envelope(res.body) || {ok: false, code: 'NO_RESPONSE', message: MSG.offline};
        }, function (error) {
            return error.name === 'TimeoutError'
                    ? {ok: false, code: 'TIMEOUT', message: MSG.timeout}
                    : {ok: false, code: 'NETWORK', message: MSG.offline};
        });
    }

    function secondsLeft(deadlineMs, nowMs) {
        return Math.max(0, Math.ceil((deadlineMs - nowMs) / 1000));
    }

    function mmss(seconds) {
        return String(Math.floor(seconds / 60)).padStart(2, '0') + ':' + String(seconds % 60).padStart(2, '0');
    }

    function bump(element) {
        var next = Number(element.dataset.value) + 1;
        element.dataset.value = String(next);
        return next;
    }

    var UI = {MSG: MSG, createGuard: createGuard, fetchWithDeadline: fetchWithDeadline, postJson: postJson,
        secondsLeft: secondsLeft, mmss: mmss, bump: bump};

    if (typeof module !== 'undefined' && module.exports) {
        module.exports = UI;
    } else {
        root.UI = UI;
    }
})(typeof window !== 'undefined' ? window : globalThis);
