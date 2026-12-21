(function () {
    'use strict';

    var loading = document.getElementById('loading');
    var message = document.getElementById('startup-message');
    var refresh = document.getElementById('startup-retry');
    var textRetry = document.getElementById('text-retry');
    var app = document.getElementById('app');
    var textStatus = document.getElementById('text-status');
    var textMessage = document.getElementById('text-message');
    var statusRetry = document.getElementById('text-status-retry');
    var state = 'loading';
    var hasText = false;
    var retryText = null;

    // 提示不能依赖正在下载或已经失败的 .cvr 文案文件。
    var textPrompts = {
        en: {
            pending: { en: 'Loading English text…', 'zh-Hans': 'Loading Chinese text…', ja: 'Loading Japanese text…' },
            failed: 'Text resources could not be loaded. Check your connection and retry.',
            retained: ' The previous language is still displayed.',
            retry: 'Retry text',
            refresh: 'Refresh page',
        },
        'zh-Hans': {
            pending: { en: '正在加载英文文案…', 'zh-Hans': '正在加载中文文案…', ja: '正在加载日文文案…' },
            failed: '文案加载失败，请检查网络后重试。',
            retained: '当前仍显示上一套可用文案。',
            retry: '重试文案',
            refresh: '刷新页面',
        },
        ja: {
            pending: { en: '英語のテキストを読み込み中…', 'zh-Hans': '中国語のテキストを読み込み中…', ja: '日本語のテキストを読み込み中…' },
            failed: 'テキストを読み込めませんでした。接続を確認して、もう一度お試しください。',
            retained: ' 直前の表示言語を使い続けています。',
            retry: 'テキストを再読み込み',
            refresh: 'ページを再読み込み',
        },
    };

    function promptLanguage(tag) {
        return Object.hasOwn(textPrompts, tag) ? tag : 'en';
    }

    function stopListening() {
        globalThis.removeEventListener('error', onError, true);
        globalThis.removeEventListener('unhandledrejection', onRejection);
    }

    function fail(text) {
        if (state !== 'loading') return;
        state = 'failed';
        stopListening();
        loading.lang = 'en';
        loading.setAttribute('role', 'alert');
        message.textContent = text;
        textRetry.hidden = true;
        retryText = null;
        // 整页重载，避免在部分初始化的 Wasm/Skiko 运行时上重复启动。
        refresh.textContent = 'Retry / reload page';
    }

    function initializationFailed() {
        fail('KrossForge Workbench could not start. Check your connection and retry. If the problem persists, use a current Chrome, Firefox or Safari with WasmGC support; WebAssembly or graphics initialization may have failed.');
    }

    function onError(event) {
        // 图片等非关键资源失败不应阻止应用启动；Wasm fetch 失败由 rejection 兜底。
        if (event.target && event.target !== globalThis && event.target.tagName !== 'SCRIPT') return;
        initializationFailed();
    }

    function onRejection() {
        initializationFailed();
    }

    function retryResources() {
        if (retryText) {
            var retry = retryText;
            retryText = null;
            textRetry.disabled = true;
            statusRetry.disabled = true;
            retry();
        }
    }
    textRetry.onclick = retryResources;
    statusRetry.onclick = retryResources;

    // 文案故障与 Wasm 初始化失败分开：可以在当前 Composition 内重试，保留当前页面状态。
    globalThis.krossforgeTextResources = function (requested, displayed, phase, retry) {
        if (state === 'failed' || !['loading', 'ready', 'failed'].includes(phase)) return;
        hasText = Boolean(displayed);
        retryText = phase === 'failed' ? retry : null;
        app.setAttribute('aria-busy', hasText ? 'false' : 'true');
        if (displayed) app.lang = displayed;
        var language = promptLanguage(displayed || requested);
        var copy = textPrompts[language];
        var target = displayed ? textStatus : loading;
        var label = displayed ? textMessage : message;
        var button = displayed ? statusRetry : textRetry;
        target.lang = language;
        target.setAttribute('role', phase === 'failed' ? 'alert' : 'status');
        label.textContent = phase === 'failed' ? copy.failed + (displayed ? copy.retained : '') :
            copy.pending[promptLanguage(requested)];
        button.textContent = copy.retry;
        if (!displayed) refresh.textContent = copy.refresh;
        button.hidden = phase !== 'failed';
        button.disabled = false;
        textStatus.hidden = !displayed || phase === 'ready';
    };

    // 只有成功转换到 Ready 才允许 Kotlin 记录启动成功；致命失败不能被迟到的绘制覆盖。
    globalThis.krossforgeAppReady = function () {
        if (state !== 'loading' || !hasText) return false;
        state = 'ready';
        stopListening();
        loading.hidden = true;
        return true;
    };

    globalThis.addEventListener('error', onError, true);
    globalThis.addEventListener('unhandledrejection', onRejection);

    // 此处仅检查基础 API；WasmGC 等能力由实际初始化结果决定。
    if (typeof globalThis.WebAssembly !== 'object' || globalThis.WebAssembly === null) {
        fail('WebAssembly is unavailable. Please use a current Chrome, Firefox or Safari with WasmGC support.');
        return;
    }

    var script = document.createElement('script');
    script.src = 'krossforge-workbench.js';
    script.onerror = function () {
        fail('The application script could not be loaded. Check your connection and retry.');
    };
    try {
        document.body.appendChild(script);
    } catch {
        initializationFailed();
        console.error('KrossForge Workbench could not insert the application script.');
    }
})();
