package dji.v5.ux.media.livestream.config

/**
 * 非敏感直播配置的持久化抽象。实现方必须保证只读写 [PersistedLiveStreamConfig] 中的字段，
 * 不得持久化密码或 token。
 */
interface LiveStreamConfigStore {

    fun load(): PersistedLiveStreamConfig

    fun save(config: PersistedLiveStreamConfig)
}
