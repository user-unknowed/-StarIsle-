package com.starisle.student.di

import android.content.Context
import com.starisle.student.data.api.AiApiService
import com.starisle.student.data.api.LocalChatApiService
import com.starisle.student.data.api.RetrofitFactory
import com.starisle.student.data.api.ServerConfig
import com.starisle.student.data.api.StudentApiService
import com.starisle.student.data.db.MemoryDao
import com.starisle.student.data.db.MemoryDatabase
import com.starisle.student.data.db.MemoryStorageService
import com.starisle.student.data.repo.AiRepository
import com.starisle.student.data.repo.MemoryRepository
import com.starisle.student.data.repo.StudentRepository
import com.starisle.student.util.MaintenanceScheduler
import com.starisle.student.util.StorageMonitor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt 依赖注入模块。
 *
 * 提供：
 * - [AiApiService]：基于 Retrofit 的 AI 接口（默认指向智谱）
 * - [AiRepository]：AI 仓储
 * - [MemoryDao] / [MemoryStorageService] / [MemoryRepository]：本地存储链
 * - [MaintenanceScheduler] / [StorageMonitor]：后台维护与监控
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideAiApiService(): AiApiService =
        RetrofitFactory.createAi("https://open.bigmodel.cn/api/paas/v4/")

    /** 本地模型对话服务：基地址在每次请求时按当前配置解析，支持应用内改地址后即时生效 */
    @Provides
    @Singleton
    fun provideLocalChatApiService(): LocalChatApiService =
        RetrofitFactory.createLocalChat(ServerConfig.DEFAULT_AI_BASE_URL)

    /** 学生端业务接口（知识库 / 量表 / 树人互助 / 打卡） */
    @Provides
    @Singleton
    fun provideStudentApiService(): StudentApiService =
        RetrofitFactory.createStudent(ServerConfig.DEFAULT_AI_BASE_URL)

    @Provides
    @Singleton
    fun provideStudentRepository(
        api: StudentApiService,
        @ApplicationContext context: Context,
    ): StudentRepository = StudentRepository(api, context)

    @Provides
    @Singleton
    fun provideAiRepository(
        apiService: AiApiService,
        localChatApiService: LocalChatApiService,
        @ApplicationContext context: Context,
    ): AiRepository = AiRepository(apiService, localChatApiService, context)

    @Provides
    @Singleton
    fun provideMemoryDatabase(@ApplicationContext context: Context): MemoryDatabase =
        MemoryDatabase.getInstance(context)

    @Provides
    @Singleton
    fun provideMemoryDao(db: MemoryDatabase): MemoryDao = db.memoryDao()

    @Provides
    @Singleton
    fun provideMemoryStorageService(
        @ApplicationContext context: Context,
    ): MemoryStorageService = MemoryStorageService(context)

    @Provides
    @Singleton
    fun provideMemoryRepository(
        storageService: MemoryStorageService,
    ): MemoryRepository = MemoryRepository(storageService)

    @Provides
    @Singleton
    fun provideMaintenanceScheduler(
        @ApplicationContext context: Context,
        storageService: MemoryStorageService,
    ): MaintenanceScheduler = MaintenanceScheduler(context, storageService)

    @Provides
    @Singleton
    fun provideStorageMonitor(
        storageService: MemoryStorageService,
    ): StorageMonitor = StorageMonitor(storageService)
}
