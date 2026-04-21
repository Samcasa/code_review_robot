package com.samcasa.codereview.ui

import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.content.ContentFactory

/**
 * Review Tool Window 工厂类。
 * 在 IntelliJ 平台中注册并创建 Review 面板。
 */
class ReviewToolWindowFactory : ToolWindowFactory {

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val reviewPanel = ReviewPanel(project)
        @Suppress("DEPRECATION")
        val contentFactory = ContentFactory.SERVICE.getInstance()
        val content = contentFactory.createContent(reviewPanel, "", false)
        toolWindow.contentManager.addContent(content)
    }
}
