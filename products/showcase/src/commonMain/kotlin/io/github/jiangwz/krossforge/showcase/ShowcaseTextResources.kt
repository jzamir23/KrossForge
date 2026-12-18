package io.github.jiangwz.krossforge.showcase

import io.github.jiangwz.krossforge.presentation.appframe.AppTextResourceState

public typealias TextResourcePhase = io.github.jiangwz.krossforge.presentation.appframe.TextResourcePhase

/** 宿主仅接收加载状态与显式重试入口，不负责解析共享资源。 */
public typealias ShowcaseTextResourceState = AppTextResourceState
