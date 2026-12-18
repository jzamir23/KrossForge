// 仅挂在测试运行器上。用同源请求对照 Cookie 和缓存策略，计数确认浏览器没有跟随跳转。
// 此用例实等 2 秒错误体期限，给本地网络和断连通知保留余量。
config.client.mocha = { ...config.client.mocha, timeout: 6000 };
config.plugins.push({
    'middleware:workbench': ['factory', function () {
        const closed = new Set();
        let targets = 0;
        let requests = 0;
        return function (req, res, next) {
            const route = /^\/__workbench_test\/(control|redirect|target|chat|partial|full|closed)$/.exec(req.url);
            if (!route) return next();
            req.resume();
            if (route[1] === 'partial' || route[1] === 'full') {
                closed.delete(route[1]);
                res.once('close', () => closed.add(route[1]));
                res.writeHead(400, { 'Content-Type': 'application/json' });
                res.write(' '.repeat(route[1] === 'full' ? 16384 : 1));
                return;
            }
            if (route[1] === 'control') {
                targets = 0;
                requests = 0;
            }
            if (route[1] === 'redirect') {
                res.writeHead(307, { Location: '/__workbench_test/target' });
                return res.end();
            }
            if (route[1] === 'target') targets++;
            const cookie = (req.headers.cookie || '').split(/;\s*/).includes('wbFixture=synthetic');
            const reply = () => {
                const content = route[1] === 'closed'
                    ? Array.from(closed).sort().join('/')
                    : [req.method, cookie, ++requests, targets].join('/');
                res.writeHead(200, { 'Content-Type': 'application/json', 'Cache-Control': 'public, max-age=600' });
                res.end(JSON.stringify({ choices: [{ message: { content }, finish_reason: 'stop' }] }));
            };
            // 断连与检查经不同连接到达，允许 Node 先收到检查请求。
            if (route[1] === 'closed' && closed.size !== 2) setTimeout(reply, 500);
            else reply();
        };
    }]
});
config.middleware = (config.middleware || []).concat('workbench');

// 本地可选择前台 Chrome 做双窗口检查，CI 沿用默认无头运行器。
if (process.env.WORKBENCH_VISIBLE_CHROME === '1') {
    config.customLaunchers = {
        ...config.customLaunchers,
        WorkbenchChrome: { base: 'Chrome', flags: ['--disable-popup-blocking'] },
    };
    config.browsers = ['WorkbenchChrome'];
}
