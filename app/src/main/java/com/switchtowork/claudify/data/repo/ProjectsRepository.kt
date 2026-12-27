package com.switchtowork.claudify.data.repo

import com.switchtowork.claudify.data.model.Project
import com.switchtowork.claudify.data.model.ProjectDoc
import com.switchtowork.claudify.data.model.ProjectFile
import com.switchtowork.claudify.data.remote.ClaudeException
import com.switchtowork.claudify.data.remote.ClaudeWebClient
import com.switchtowork.claudify.data.settings.AuthMode
import com.switchtowork.claudify.data.settings.SettingsStore

/** Projects are a claude.ai feature; with an API key the app says so instead of failing obscurely. */
class ProjectsRepository(
    private val settings: SettingsStore,
    private val web: ClaudeWebClient,
) {
    private fun requireWeb() {
        if (settings.authMode != AuthMode.COOKIE) {
            throw ClaudeException("Projects need the claude.ai cookie sign-in. Switch back to it in Settings.")
        }
    }

    suspend fun list(): List<Project> {
        requireWeb()
        return web.listProjects()
    }

    suspend fun get(uuid: String): Project {
        requireWeb()
        return web.getProject(uuid)
    }

    suspend fun create(name: String, description: String): Project {
        requireWeb()
        return web.createProject(name, description)
    }

    suspend fun update(
        uuid: String,
        name: String? = null,
        description: String? = null,
        instructions: String? = null,
    ): Project {
        requireWeb()
        return web.updateProject(uuid, name, description, instructions)
    }

    suspend fun delete(uuid: String) {
        requireWeb()
        web.deleteProject(uuid)
    }

    suspend fun docs(projectUuid: String): List<ProjectDoc> {
        requireWeb()
        return web.listProjectDocs(projectUuid)
    }

    suspend fun addDoc(projectUuid: String, fileName: String, content: String) {
        requireWeb()
        web.addProjectDoc(projectUuid, fileName, content)
    }

    suspend fun deleteDoc(projectUuid: String, docUuid: String) {
        requireWeb()
        web.deleteProjectDoc(projectUuid, docUuid)
    }

    suspend fun files(projectUuid: String): List<ProjectFile> {
        requireWeb()
        return web.listProjectFiles(projectUuid)
    }

    suspend fun uploadFile(projectUuid: String, name: String, mime: String, bytes: ByteArray): ProjectFile {
        requireWeb()
        return web.uploadProjectFile(projectUuid, name, mime, bytes)
    }

    suspend fun deleteFile(projectUuid: String, fileUuid: String) {
        requireWeb()
        web.deleteProjectFiles(projectUuid, listOf(fileUuid))
    }
}
