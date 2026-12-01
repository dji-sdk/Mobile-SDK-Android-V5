package com.dji.open.pilot.plugin.common

import androidx.lifecycle.LiveData
import com.dji.open.pilot.plugin.main.MainViewModel
import dji.open.pilot.client.manager.ServerState

/**
 * 服务端连接状态来源抽象，生产实现复用全局 [MainViewModel] 的 serverState，测试可注入 Fake。
 */
interface ServerConnectionStateSource {
    val serverState: LiveData<ServerState>
}

internal class MainViewModelServerConnectionStateSource(
    mainViewModel: MainViewModel
) : ServerConnectionStateSource {

    override val serverState: LiveData<ServerState> = mainViewModel.serverState
}
