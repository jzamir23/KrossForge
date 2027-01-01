// 三款应用的 Skiko Wasm 约 8.25 MiB，应用 Wasm 约 5 MiB，入口 JS 约 560 KiB。
config.performance = {
    hints: "warning",
    maxAssetSize: 9 * 1024 * 1024,
    maxEntrypointSize: 640 * 1024,
};

// Ktor 仅在非浏览器 WebSocket 分支动态加载 ws。生成文件还包含其他库和业务代码，
// 因此按告警位置核对完整绑定行，生成格式变化时恢复告警。
const ktorImports = config.entry.main[0].replace(/\.mjs$/, ".import-object.mjs");
config.ignoreWarnings = [
    ...(config.ignoreWarnings || []),
    (warning) => {
        if (warning.message !== "Critical dependency: the request of a dependency is an expression" ||
            warning.module?.resource !== ktorImports) return false;

        const source = warning.module.originalSource()?.source().toString();
        const line = source?.split("\n")[warning.loc?.start?.line - 1];
        return line?.trim() === "'io.ktor.client.utils.makeImport' : (name) => import(name),";
    },
];
