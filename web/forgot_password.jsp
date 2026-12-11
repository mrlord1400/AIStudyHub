<%@ page language="java" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8"%>
<!DOCTYPE html>
<html lang="vi" class="dark">
    <head>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <title>AI Study Hub - Quên mật khẩu</title>
        <script src="https://cdn.tailwindcss.com"></script>
        <script>
            tailwind.config = {darkMode: 'class'};
        </script>
        <link href="https://fonts.googleapis.com/css2?family=Inter:wght@400;500;600;700&display=swap" rel="stylesheet">
        <style type="text/tailwindcss">
            html.dark body { background-color: #111827; color: #f3f4f6; }
            html.dark .form-container { background-color: #111827; }
            html.dark .input-field { background-color: #374151; border-color: #4b5563; color: #ffffff; }
            html.dark .input-field:focus { background-color: #1f2937; border-color: #5c3cf5; }
            .bg-brand-gradient { background: linear-gradient(135deg, #4f22ffd1 0%, #7c3aed 100%); }
            .otp-box { width: 3rem; height: 3.5rem; text-align: center; font-size: 1.5rem; font-weight: 600; }
        </style>
    <%@ include file="/WEB-INF/jspf/csrf_head.jspf" %>
    </head>

    <body class="flex min-h-screen w-full text-gray-800 dark:text-gray-100 bg-[#f8fafc]">
        <div class="flex flex-col md:flex-row min-h-screen w-full">
            <div class="w-full md:w-1/2 flex flex-col justify-between items-center p-8 bg-white dark:bg-gray-900 min-h-screen form-container">
                <div class="hidden md:block"></div>

                <main class="w-full max-w-md my-auto">
                    <div class="text-center mb-8">
                        <div class="inline-flex items-center justify-center w-20 h-20 bg-[#5c3cf5] text-white rounded-[24px] mb-4 shadow-lg shadow-indigo-600/20">
                            <svg class="w-12 h-12" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" viewBox="0 0 24 24">
                            <path d="M12 3.5L2 8.5L12 13.5L22 8.5L12 3.5Z" />
                            <path d="M6 11V15.5C6 18 8.5 20 12 20C15.5 20 18 18 18 15.5V11" />
                            </svg>
                        </div>
                        <h1 class="text-3xl font-bold text-gray-900 dark:text-white tracking-tight">AI Study Hub</h1>
                        <p id="step-subtitle" class="text-sm text-gray-500 dark:text-gray-400 mt-1">Khôi phục mật khẩu của bạn</p>
                    </div>

                    <div id="step-email">
                        <div id="email-alert" role="alert" class="hidden mb-4 p-3 text-sm text-center rounded-lg border"></div>
                        <div class="mb-4">
                            <label for="input-email" class="block text-sm font-medium text-gray-700 dark:text-gray-300 mb-2">Email tài khoản</label>
                            <input type="email" id="input-email" placeholder="your.email@fpt.edu.vn" class="input-field w-full px-4 py-3 bg-[#f3f3f5] rounded-xl text-sm">
                        </div>
                        <button id="btn-send-otp" type="button" class="w-full bg-[#5c3cf5] text-white py-3 rounded-xl font-semibold hover:bg-indigo-700 shadow-md">Gửi mã xác nhận</button>
                        <a href="login.jsp" class="block text-center text-xs font-semibold text-[#5c3cf5] dark:text-indigo-400 hover:underline mt-6">← Quay lại đăng nhập</a>
                    </div>

                    <div id="step-otp" class="hidden">
                        <p class="text-sm text-gray-500 dark:text-gray-400 text-center mb-6">
                            Nếu email này tồn tại trong hệ thống, mã xác nhận 6 số đã được gửi đến <br>
                            <span id="otp-target-email" class="font-semibold text-gray-800 dark:text-gray-200"></span>
                        </p>
                        <div id="otp-alert" role="alert" class="hidden mb-4 p-3 text-sm text-center rounded-lg border"></div>
                        <div class="flex justify-center gap-2 mb-4">
                            <input type="text" maxlength="1" inputmode="numeric" aria-label="Chữ số 1" autocomplete="one-time-code" class="otp-digit otp-box input-field bg-[#f3f3f5] rounded-xl focus:ring-2 focus:ring-indigo-500">
                            <input type="text" maxlength="1" inputmode="numeric" aria-label="Chữ số 2" class="otp-digit otp-box input-field bg-[#f3f3f5] rounded-xl focus:ring-2 focus:ring-indigo-500">
                            <input type="text" maxlength="1" inputmode="numeric" aria-label="Chữ số 3" class="otp-digit otp-box input-field bg-[#f3f3f5] rounded-xl focus:ring-2 focus:ring-indigo-500">
                            <input type="text" maxlength="1" inputmode="numeric" aria-label="Chữ số 4" class="otp-digit otp-box input-field bg-[#f3f3f5] rounded-xl focus:ring-2 focus:ring-indigo-500">
                            <input type="text" maxlength="1" inputmode="numeric" aria-label="Chữ số 5" class="otp-digit otp-box input-field bg-[#f3f3f5] rounded-xl focus:ring-2 focus:ring-indigo-500">
                            <input type="text" maxlength="1" inputmode="numeric" aria-label="Chữ số 6" class="otp-digit otp-box input-field bg-[#f3f3f5] rounded-xl focus:ring-2 focus:ring-indigo-500">
                        </div>
                        <p class="text-center text-sm text-gray-500 dark:text-gray-400 mb-6">Mã hết hạn sau <span id="countdown" data-seconds="<%= Utils.AuthLimits.otpValidMs() / 1000 %>" class="font-semibold text-[#5c3cf5]">02:00</span></p>
                        <button id="btn-verify-otp" type="button" class="w-full bg-[#5c3cf5] text-white py-3 rounded-xl font-semibold hover:bg-indigo-700 shadow-md">Xác nhận</button>
                        <button id="btn-resend-otp" type="button" class="w-full text-[#5c3cf5] dark:text-indigo-400 py-3 rounded-xl font-semibold text-sm hover:underline mt-2">Gửi lại mã</button>
                        <a href="login.jsp" class="block text-center text-xs font-semibold text-gray-400 hover:underline mt-4">← Quay lại đăng nhập</a>
                    </div>
                </main>
                <p class="text-center text-xs text-gray-400 mt-6 font-medium">Dự án SWP391 - Đại học FPT</p>
            </div>

            <div class="hidden md:flex w-full md:w-1/2 bg-brand-gradient items-center justify-center p-16 text-white min-h-screen">
                <div class="max-w-lg w-full">
                    <h2 class="text-4xl font-bold mb-4 leading-tight tracking-tight">Chào mừng đến với AI Study Hub</h2>
                    <p class="text-lg mb-10 text-purple-100 font-light leading-relaxed">Nền tảng quản lý và chia sẻ tài liệu học tập thông minh với sức mạnh của AI</p>

                    <div class="space-y-6">
                        <div class="flex items-start">
                            <div class="w-11 h-11 bg-white/15 rounded-xl flex items-center justify-center mr-4 flex-shrink-0 backdrop-blur-sm">
                                <svg class="w-5 h-5 text-white" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M9 12h6m-6 4h6m2 5H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z"></path></svg>
                            </div>
                            <div>
                                <h3 class="font-semibold text-base mb-0.5">Quản lý tài liệu thông minh</h3>
                                <p class="text-sm text-purple-100/80">Tổ chức và quản lý tài liệu học tập một cách hiệu quả</p>
                            </div>
                        </div>

                        <div class="flex items-start">
                            <div class="w-11 h-11 bg-white/15 rounded-xl flex items-center justify-center mr-4 flex-shrink-0 backdrop-blur-sm">
                                <svg class="w-5 h-5 text-white" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M8 10h.01M12 10h.01M16 10h.01M9 16H5a2 2 0 01-2-2V6a2 2 0 012-2h14a2 2 0 012 2v8a2 2 0 01-2 2h-5l-5 5v-5z"></path></svg>
                            </div>
                            <div>
                                <h3 class="font-semibold text-base mb-0.5">AI Chatbot hỗ trợ học tập</h3>
                                <p class="text-sm text-purple-100/80">Trợ lý AI giúp bạn giải đáp thắc mắc và học tập hiệu quả hơn</p>
                            </div>
                        </div>
                    </div>

                </div>
            </div>

        </div>

        <script src="<%= request.getContextPath()%>/js/ui.js"></script>
        <script>
            const stepEmail = document.getElementById('step-email');
            const stepOtp = document.getElementById('step-otp');
            const subtitle = document.getElementById('step-subtitle');

            const inputEmail = document.getElementById('input-email');
            const emailAlert = document.getElementById('email-alert');
            const btnSendOtp = document.getElementById('btn-send-otp');

            const otpAlert = document.getElementById('otp-alert');
            const otpDigits = document.querySelectorAll('.otp-digit');
            const otpTargetEmail = document.getElementById('otp-target-email');
            const countdownEl = document.getElementById('countdown');
            const btnVerifyOtp = document.getElementById('btn-verify-otp');
            const btnResendOtp = document.getElementById('btn-resend-otp');

            function showAlert(el, message, type) {
                el.classList.remove('hidden', 'bg-red-50', 'text-red-600', 'bg-green-50', 'text-green-600');
                if (type === 'success') {
                    el.classList.add('bg-green-50', 'text-green-600');
                } else {
                    el.classList.add('bg-red-50', 'text-red-600');
                }
                el.innerText = message;
                el.classList.remove('hidden');
            }

            const OTP_SECONDS = Number(countdownEl.dataset.seconds);
            const API = '<%= request.getContextPath()%>/ForgotPasswordController';
            const guard = UI.createGuard();
            let currentEmail = '';
            let countdownTimer = null;
            let expiresAt = 0;

            function api(action, extra) {
                return UI.postJson(API, Object.assign({action: action, email: currentEmail}, extra), 30000);
            }

            // Một request tại một thời điểm cho cả ba nút: trả lời cũ không bao giờ đè lên mã mới.
            function once(button, busyLabel, work) {
                return guard.run('otp', async () => {
                    const label = button.innerText;
                    const buttons = [btnSendOtp, btnResendOtp, btnVerifyOtp];
                    buttons.forEach(b => b.disabled = true);
                    button.innerText = busyLabel;
                    let leaving = false;
                    try {
                        leaving = await work();
                    } finally {
                        button.innerText = label;
                        if (!leaving) {
                            buttons.forEach(b => b.disabled = false);
                            syncExpiry();
                        }
                    }
                });
            }

            function expired() {
                return expiresAt > 0 && UI.secondsLeft(expiresAt, Date.now()) === 0;
            }

            function syncExpiry() {
                btnVerifyOtp.classList.toggle('opacity-50', expired());
                if (expired()) {
                    btnVerifyOtp.disabled = true;
                }
            }

            function tick() {
                const left = UI.secondsLeft(expiresAt, Date.now());
                countdownEl.innerText = left > 0 ? UI.mmss(left) : 'Hết hạn';
                if (left === 0) {
                    clearInterval(countdownTimer);
                    syncExpiry();
                    showAlert(otpAlert, 'Mã OTP đã hết hạn. Vui lòng bấm "Gửi lại mã".', 'error');
                }
            }

            // Đếm theo đồng hồ, không theo số lần setInterval chạy (tab ẩn bị làm chậm).
            function startCountdown() {
                clearInterval(countdownTimer);
                expiresAt = Date.now() + OTP_SECONDS * 1000;
                btnVerifyOtp.disabled = false;
                syncExpiry();
                tick();
                countdownTimer = setInterval(tick, 1000);
            }

            function showOtpStep() {
                otpTargetEmail.innerText = currentEmail;
                stepEmail.classList.add('hidden');
                stepOtp.classList.remove('hidden');
                subtitle.innerText = 'Nhập mã xác nhận được gửi qua Email';
                otpAlert.classList.add('hidden');
                otpDigits.forEach(d => d.value = '');
                startCountdown();
                otpDigits[0].focus();
            }

            const SEND_TIMEOUT = 'Máy chủ phản hồi chậm. Mã có thể đã được gửi: hãy kiểm tra email trước khi bấm "Gửi lại mã".';

            async function send(alertBox) {
                const data = await api('sendOTP', {});
                if (data.ok) {
                    showOtpStep();
                } else if (data.code === 'TIMEOUT') {
                    showOtpStep();   // quá hạn chờ không phải là thất bại: cho nhập mã nếu nó đến
                    showAlert(otpAlert, SEND_TIMEOUT, 'error');
                } else {
                    showAlert(alertBox, data.message, 'error');
                }
                return false;
            }

            btnSendOtp.addEventListener('click', () => {
                const email = inputEmail.value.trim();
                if (!email) {
                    showAlert(emailAlert, 'Vui lòng nhập email.', 'error');
                    return;
                }
                currentEmail = email;
                once(btnSendOtp, 'Đang gửi...', () => send(emailAlert));
            });

            btnResendOtp.addEventListener('click', () => once(btnResendOtp, 'Đang gửi lại...', () => send(otpAlert)));

            btnVerifyOtp.addEventListener('click', () => {
                const otp = Array.from(otpDigits).map(d => d.value).join('');
                if (otp.length !== 6) {
                    showAlert(otpAlert, 'Vui lòng nhập đủ 6 số.', 'error');
                    return;
                }
                once(btnVerifyOtp, 'Đang xác nhận...', async () => {
                    const data = await api('verifyOTP', {otp: otp});
                    if (data.ok) {
                        clearInterval(countdownTimer);
                        window.location.href = 'reset_password.jsp?email=' + encodeURIComponent(currentEmail);
                        return true;   // đang rời trang: giữ nút bị khóa
                    }
                    showAlert(otpAlert, data.message, 'error');
                    if (data.code === 'OTP_INVALID') {
                        otpDigits.forEach(d => d.value = '');   // lỗi mạng thì giữ lại số đã nhập
                        otpDigits[0].focus();
                    }
                    return false;
                });
            });

            otpDigits.forEach((input, idx) => {
                input.addEventListener('input', () => {
                    input.value = input.value.replace(/[^0-9]/g, '');
                    if (input.value && idx < otpDigits.length - 1)
                        otpDigits[idx + 1].focus();
                });
                input.addEventListener('keydown', (e) => {
                    if (e.key === 'Backspace' && !input.value && idx > 0)
                        otpDigits[idx - 1].focus();
                });
                input.addEventListener('paste', (e) => {
                    e.preventDefault();
                    const pasted = (e.clipboardData || window.clipboardData).getData('text').replace(/[^0-9]/g, '');
                    pasted.split('').slice(0, otpDigits.length).forEach((ch, i) => {
                        otpDigits[i].value = ch;
                    });
                    const nextEmpty = Array.from(otpDigits).findIndex(d => !d.value);
                    (nextEmpty === -1 ? otpDigits[otpDigits.length - 1] : otpDigits[nextEmpty]).focus();
                });
            });

            document.getElementById('input-email').addEventListener('keydown', (e) => {
                if (e.key === 'Enter')
                    btnSendOtp.click();
            });
        </script>
    </body>
</html>