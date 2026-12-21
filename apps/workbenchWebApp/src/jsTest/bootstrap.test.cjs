const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const resources = path.join(__dirname, '../wasmJsMain/resources');
const source = readFileSync(path.join(resources, 'bootstrap.js'), 'utf8');
const html = readFileSync(path.join(resources, 'index.html'), 'utf8');

function start({ webAssembly = {}, appendError, duringAppend, missingWebAssembly = false } = {}) {
    const elements = Object.fromEntries([
        'loading', 'startup-message', 'startup-retry', 'app', 'text-status', 'text-message', 'text-retry', 'text-status-retry',
    ].map(id => [id, {
        hidden: ['text-status', 'text-retry', 'text-status-retry'].includes(id),
        textContent: id === 'startup-message' ? 'Loading KrossForge Workbench…' : 'Refresh page',
        attributes: {},
        setAttribute(name, value) { this.attributes[name] = value; },
    }]));
    const scripts = [];
    const errors = [];
    const listeners = new Map();
    let reloads = 0;
    const context = vm.createContext({
        WebAssembly: webAssembly,
        console: { error(...args) { errors.push(args.join(' ')); } },
        location: { reload() { reloads++; } },
        document: {
            getElementById(id) { return elements[id]; },
            createElement(tag) {
                assert.equal(tag, 'script');
                return {};
            },
            body: {
                appendChild(script) {
                    if (appendError) throw appendError;
                    scripts.push(script);
                    duringAppend?.(context, listeners);
                },
            },
        },
        addEventListener(type, handler, capture = false) {
            const entries = listeners.get(type) ?? [];
            entries.push({ handler, capture });
            listeners.set(type, entries);
        },
        removeEventListener(type, handler, capture = false) {
            listeners.set(type, (listeners.get(type) ?? []).filter(entry =>
                entry.handler !== handler || entry.capture !== capture));
        },
    });
    context.window = context;
    if (missingWebAssembly) vm.runInContext('delete globalThis.WebAssembly', context);
    vm.runInContext(source, context, { filename: 'bootstrap.js' });
    return {
        context, elements, scripts, errors,
        get reloads() { return reloads; },
        listenerCount() { return [...listeners.values()].flat().length; },
        emit(type, event = {}) {
            for (const { handler } of [...listeners.get(type) ?? []]) handler(event);
        },
    };
}

function textReady(app, language = 'en') {
    app.context.krossforgeTextResources(language, language, 'ready', () => {});
}

function assertFailure(app) {
    assert.equal(app.elements.loading.hidden, false);
    assert.equal(app.elements.loading.attributes.role, 'alert');
    assert.match(app.elements['startup-retry'].textContent, /Retry/);
    assert.equal(app.listenerCount(), 0);
}

test('脚本加载完成仍保持 Loading，只有应用 ready 才隐藏', () => {
    const app = start();
    assert.equal(app.scripts.length, 1);
    assert.equal(app.scripts[0].src, 'krossforge-workbench.js');
    app.scripts[0].onload?.();
    assert.equal(app.elements.loading.hidden, false);
    assert.match(app.elements['startup-message'].textContent, /Loading/);
    assert.equal(app.listenerCount(), 2);
    assert.equal(app.context.krossforgeAppReady(), false);
    assert.equal(app.elements.loading.hidden, false);
    textReady(app);
    assert.equal(app.context.krossforgeAppReady(), true);
    assert.equal(app.elements.loading.hidden, true);
    assert.equal(app.listenerCount(), 0);
    assert.equal(app.context.krossforgeAppReady(), false);
    assert.equal(app.elements.loading.hidden, true);
});

test('WebAssembly 不可用时提示兼容性问题且不注入应用脚本', () => {
    for (const webAssembly of [null, false]) {
        const app = start({ webAssembly });
        assertFailure(app);
        assert.equal(app.scripts.length, 0);
        assert.match(app.elements['startup-message'].textContent, /WebAssembly is unavailable/);
        app.context.krossforgeAppReady();
        assert.equal(app.elements.loading.hidden, false);
    }
    // 缺失全局属性与 null 均不能继续启动。
    const app = start({ missingWebAssembly: true });
    assertFailure(app);
    assert.equal(app.scripts.length, 0);
});

test('应用脚本网络失败保留提示与重试入口，迟到的 ready 不覆盖失败', () => {
    const app = start();
    app.scripts[0].onerror();
    assertFailure(app);
    assert.match(app.elements['startup-message'].textContent, /script could not be loaded/);
    assert.equal(app.context.krossforgeAppReady(), false);
    assert.equal(app.elements.loading.hidden, false);
});

test('脚本 load 后的 Wasm/Skiko 异步 rejection 仍进入失败状态', () => {
    for (const reason of [new Error('WasmGC compilation failed'), 'Skiko failed', null]) {
        const app = start();
        app.scripts[0].onload?.();
        app.emit('unhandledrejection', { reason });
        assertFailure(app);
        assert.match(app.elements['startup-message'].textContent, /WasmGC/);
        app.context.krossforgeAppReady();
        assert.equal(app.elements.loading.hidden, false);
    }
});

test('启动期全局异常和资源错误均提供兜底，且不吞浏览器诊断', () => {
    for (const event of [{ error: new Error('initialization failed') }, { target: { tagName: 'SCRIPT' } }]) {
        const app = start();
        event.preventDefault = () => assert.fail('不得屏蔽原始错误');
        app.emit('error', event);
        assertFailure(app);
    }
});

test('非关键图片等资源失败不阻止启动', () => {
    const app = start();
    app.emit('error', { target: { tagName: 'IMG' } });
    app.emit('error', { target: { tagName: 'LINK' } });
    assert.equal(app.elements.loading.attributes.role, undefined);
    assert.equal(app.listenerCount(), 2);
    textReady(app);
    app.context.krossforgeAppReady();
    assert.equal(app.elements.loading.hidden, true);
});

test('错误监听器在应用脚本插入前安装', () => {
    const app = start({
        duringAppend(context, listeners) {
            assert.equal(listeners.get('error').length, 1);
            assert.equal(listeners.get('error')[0].capture, true);
            assert.equal(listeners.get('unhandledrejection').length, 1);
            context.krossforgeTextResources('en', 'en', 'ready', () => {});
            context.krossforgeAppReady();
        },
    });
    assert.equal(app.elements.loading.hidden, true);
    assert.equal(app.listenerCount(), 0);
});

test('脚本插入同步失败时结束 Loading，异常正文不进入日志或页面', () => {
    const app = start({ appendError: new Error('synthetic-private-marker') });
    assertFailure(app);
    assert.doesNotMatch(app.errors.join(' '), /synthetic-private-marker/);
    assert.doesNotMatch(app.elements['startup-message'].textContent, /synthetic-private-marker/);
});

test('ready 后移除启动兜底，不把运行期异常误判为初始化失败', () => {
    const app = start();
    textReady(app);
    app.context.krossforgeAppReady();
    app.emit('error');
    app.emit('unhandledrejection');
    app.scripts[0].onerror();
    assert.equal(app.elements.loading.hidden, true);
});

test('Compose 挂载容器与宿主启动提示隔离', () => {
    assert.match(html, /<div id="app"[^>]*><\/div>\s*<div id="loading"/);
    assert.match(html, /<title>KrossForge Workbench<\/title>/);
    const main = readFileSync(path.join(resources, '../kotlin/io/github/jiangwz/krossforge/workbench/web/Main.kt'), 'utf8');
    assert.match(main, /ComposeViewport\(viewportContainerId = "app"\)/);
});

test('首次文案失败可原地重试，未成功前不能 Ready', () => {
    const app = start();
    let retries = 0;
    app.context.krossforgeTextResources('en', null, 'failed', () => { retries++; });
    assert.equal(app.elements.loading.attributes.role, 'alert');
    assert.match(app.elements['startup-message'].textContent, /Text resources could not be loaded/);
    assert.equal(app.elements['text-retry'].hidden, false);
    assert.equal(app.elements.app.attributes['aria-busy'], 'true');
    assert.equal(app.context.krossforgeAppReady(), false);
    assert.equal(app.elements.loading.hidden, false);
    app.elements['text-retry'].onclick();
    app.elements['text-retry'].onclick();
    assert.equal(retries, 1);
    assert.equal(app.reloads, 0);
    app.context.krossforgeTextResources('en', null, 'loading', () => {});
    assert.equal(app.elements['text-retry'].hidden, true);
    textReady(app);
    assert.equal(app.context.krossforgeAppReady(), true);
    assert.equal(app.elements.loading.hidden, true);
    assert.equal(app.elements.app.attributes['aria-busy'], 'false');
});

test('切换失败保留旧语言，重试成功后才更新 app.lang', () => {
    const app = start();
    let retries = 0;
    textReady(app);
    app.context.krossforgeAppReady();
    app.context.krossforgeTextResources('zh-Hans', 'en', 'loading', () => {});
    assert.equal(app.elements.app.lang, 'en');
    assert.equal(app.elements['text-status'].hidden, false);
    assert.equal(app.elements['text-status'].lang, 'en');
    app.context.krossforgeTextResources('zh-Hans', 'en', 'failed', () => { retries++; });
    assert.equal(app.elements.loading.hidden, true);
    assert.equal(app.elements.app.lang, 'en');
    assert.equal(app.elements['text-status'].attributes.role, 'alert');
    assert.match(app.elements['text-message'].textContent, /previous language/);
    app.elements['text-status-retry'].onclick();
    assert.equal(retries, 1);
    textReady(app, 'zh-Hans');
    assert.equal(app.elements.app.lang, 'zh-Hans');
    assert.equal(app.elements['text-status'].hidden, true);
    assert.equal(app.reloads, 0);
});

test('中文首次失败提示自带语言声明，不依赖 cvr', () => {
    const app = start();
    app.context.krossforgeTextResources('zh-Hans', null, 'failed', () => {});
    assert.equal(app.elements.loading.lang, 'zh-Hans');
    assert.match(app.elements['startup-message'].textContent, /文案加载失败/);
    assert.equal(app.elements['text-retry'].textContent, '重试文案');
    textReady(app, 'zh-Hans');
    app.context.krossforgeAppReady();
    assert.equal(app.elements.app.lang, 'zh-Hans');
    assert.equal(app.elements.loading.hidden, true);
});

test('日文首载加载及失败提示可独立展示，原地重试后才提交 ja', () => {
    const app = start();
    app.context.krossforgeTextResources('ja', null, 'loading', () => {});
    assert.equal(app.elements.loading.lang, 'ja');
    assert.match(app.elements['startup-message'].textContent, /日本語のテキストを読み込み中/);
    let retries = 0;
    app.context.krossforgeTextResources('ja', null, 'failed', () => { retries++; });
    assert.match(app.elements['startup-message'].textContent, /テキストを読み込めませんでした/);
    assert.equal(app.elements['text-retry'].textContent, 'テキストを再読み込み');
    assert.equal(app.elements['startup-retry'].textContent, 'ページを再読み込み');
    assert.equal(app.context.krossforgeAppReady(), false);
    app.elements['text-retry'].onclick();
    assert.equal(retries, 1);
    assert.equal(app.reloads, 0);
    textReady(app, 'ja');
    assert.equal(app.elements.app.lang, 'ja');
    assert.equal(app.context.krossforgeAppReady(), true);
});

test('切换日文时提示使用当前正文语言，失败保留当前语言', () => {
    const app = start();
    textReady(app, 'zh-Hans');
    assert.equal(app.context.krossforgeAppReady(), true);
    app.context.krossforgeTextResources('ja', 'zh-Hans', 'loading', () => {});
    assert.equal(app.elements['text-status'].lang, 'zh-Hans');
    assert.match(app.elements['text-message'].textContent, /正在加载日文文案/);
    app.context.krossforgeTextResources('ja', 'zh-Hans', 'failed', () => {});
    assert.equal(app.elements.app.lang, 'zh-Hans');
    assert.match(app.elements['text-message'].textContent, /当前仍显示上一套可用文案/);
    textReady(app, 'ja');
    assert.equal(app.elements.app.lang, 'ja');
    app.context.krossforgeTextResources('en', 'ja', 'loading', () => {});
    assert.equal(app.elements['text-status'].lang, 'ja');
    assert.match(app.elements['text-message'].textContent, /英語のテキストを読み込み中/);
    app.context.krossforgeTextResources('en', 'ja', 'failed', () => {});
    assert.equal(app.elements.app.lang, 'ja');
    assert.match(app.elements['text-message'].textContent, /直前の表示言語/);
});

test('返回已可用语言可清除切换错误和过期重试回调', () => {
    const app = start();
    textReady(app);
    app.context.krossforgeAppReady();
    app.context.krossforgeTextResources('zh-Hans', 'en', 'failed', () => assert.fail('过期重试'));
    textReady(app);
    assert.equal(app.elements['text-status'].hidden, true);
    assert.equal(app.elements.app.lang, 'en');
    app.elements['text-status-retry'].onclick();
});

test('迟到的文案状态不能覆盖 Wasm 致命启动失败', () => {
    const app = start();
    app.scripts[0].onerror();
    textReady(app, 'zh-Hans');
    assert.equal(app.context.krossforgeAppReady(), false);
    assertFailure(app);
    assert.match(app.elements['startup-message'].textContent, /script could not be loaded/);
});

test('首次文案失败后若启动中断，应作废原地重试并仅保留刷新入口', () => {
    const app = start();
    app.context.krossforgeTextResources('ja', null, 'failed', () => assert.fail('过期重试'));
    app.emit('unhandledrejection');
    assertFailure(app);
    assert.equal(app.elements.loading.lang, 'en');
    assert.equal(app.elements['text-retry'].hidden, true);
    app.elements['text-retry'].onclick();
    assert.equal(app.elements['startup-retry'].hidden, false);
    assert.equal(app.context.krossforgeAppReady(), false);
});

test('HTML 仅加载 bootstrap、移除语言 hack，并提供整页刷新及 bootstrap 下载失败兜底', () => {
    const scriptTags = [...html.matchAll(/<script\b[^>]*>/g)].map(match => match[0]);
    assert.equal(scriptTags.length, 1);
    assert.match(scriptTags[0], /src="bootstrap\.js"/);
    assert.doesNotMatch(html, /Navigator\.prototype|__customLocale|onload=/);
    const app = start();
    const retryHandler = html.match(/id="startup-retry"[^>]*onclick="([^"]+)"/)[1];
    vm.runInContext(retryHandler, app.context);
    assert.equal(app.reloads, 1);
    const bootstrapErrorHandler = scriptTags[0].match(/onerror="([^"]+)"/)[1];
    vm.runInContext(bootstrapErrorHandler, app.context);
    assert.match(app.elements['startup-message'].textContent, /startup script could not be loaded/);
    assert.equal(app.elements.loading.hidden, false);
});
