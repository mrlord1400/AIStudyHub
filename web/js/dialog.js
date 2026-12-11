/*
 * Focus cho mọi [role="dialog"] (checklist §10): đưa focus vào hộp khi mở, giữ Tab bên trong, Esc bấm nút
 * [data-dialog-close] của hộp trên cùng, đóng xong trả focus về nơi đã mở. Trang không cần đổi hàm mở/đóng:
 * file này theo dõi class/style của hộp.
 */
(function (root) {
    'use strict';

    var FOCUSABLE = 'a[href], button:not([disabled]), input:not([disabled]):not([type="hidden"]),'
            + ' select:not([disabled]), textarea:not([disabled]), iframe, [tabindex]:not([tabindex="-1"])';

    function nextIndex(current, count, backwards) {
        if (count === 0) {
            return -1;
        }
        if (current < 0) {
            return backwards ? count - 1 : 0;
        }
        return (current + (backwards ? count - 1 : 1)) % count;
    }

    if (typeof module !== 'undefined' && module.exports) {
        module.exports = {nextIndex: nextIndex};
        return;
    }

    var stack = [];

    function visible(el) {
        return !el.classList.contains('hidden') && root.getComputedStyle(el).display !== 'none';
    }

    function items(el) {
        return Array.prototype.filter.call(el.querySelectorAll(FOCUSABLE), function (x) {
            return x.getClientRects().length > 0;
        });
    }

    function sync(el) {
        var at = -1;
        stack.forEach(function (entry, i) {
            if (entry.el === el) {
                at = i;
            }
        });
        if (visible(el) && at < 0) {
            stack.push({el: el, returnTo: document.activeElement});
            var first = el.querySelector('[autofocus]') || items(el)[0];
            if (first) {
                first.focus({preventScroll: true});
            }
        } else if (!visible(el) && at >= 0) {
            var back = stack.splice(at, 1)[0].returnTo;
            if (back && back.isConnected && back !== document.body) {
                back.focus();
            }
        }
    }

    document.addEventListener('keydown', function (e) {
        var top = stack[stack.length - 1];
        if (!top || e.defaultPrevented) {
            return;
        }
        if (e.key === 'Escape') {
            var close = top.el.querySelector('[data-dialog-close]');
            if (close) {
                e.preventDefault();
                close.click();
            }
        } else if (e.key === 'Tab') {
            var list = items(top.el);
            var i = nextIndex(list.indexOf(document.activeElement), list.length, e.shiftKey);
            if (i >= 0) {
                e.preventDefault();
                list[i].focus();
            }
        }
    });

    Array.prototype.forEach.call(document.querySelectorAll('[role="dialog"]'), function (el) {
        new MutationObserver(function () {
            sync(el);
        }).observe(el, {attributes: true, attributeFilter: ['class', 'style']});
        sync(el);
    });
})(typeof window !== 'undefined' ? window : this);
