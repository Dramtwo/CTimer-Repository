package com.ctimer2.util

/**
 * 版本更新日志。
 *
 * 每次发版在 [entries] 顶部加一条（versionCode 必须和 build.gradle.kts 里的一致），
 * App 启动时用「本地记住的 versionCode」和当前版本比较，不一致就弹一次更新说明。
 */
object Changelog {

    data class Entry(
        val versionCode: Int,
        val versionName: String,
        val title: String,
        val items: List<String>
    )

    val entries: List<Entry> = listOf(
        Entry(
            versionCode = 37,
            versionName = "2.13.2",
            title = "修复应用内更新校验误报",
            items = listOf(
                "修复在 2.13.0 上更新 2.13.1 时提示「校验失败：安装包已被篡改或不完整」：本地算出的摘要是大写十六进制，GitHub 给的是小写，两边被当成不相等，好包全被判成篡改",
                "现在摘要比较忽略大小写与首尾空白；签名与版本号两道校验保持不变",
                "补充对应单元测试，覆盖大小写、空白与不匹配场景"
            )
        ),
        Entry(
            versionCode = 36,
            versionName = "2.13.1",
            title = "轮盘打乱真生效 & 无令牌不再闪退",
            items = listOf(
                "修复：没填云端令牌时点「云端成绩列表」会闪退；现在会直接提示去哪里填令牌，不再发请求、不再崩",
                "云端排行榜改用 Issue 编号做列表唯一标识，即使云端存在重复上传的成绩也不会重复渲染出错",
                "轮盘「上一个打乱」「下一个打乱」不再是摆设：下一个会在最前面时生成新公式，上一个能一路翻回历史上最多 60 条，按钮下方会显示 3/12 这样的进度",
                "翻到最早一条或最新一条时会给出提示，不会毫无反应",
                "新增「设置 → 功能 → 打乱公式」：可以关掉中文口诀，只留标准字母公式（字会自动放大）",
                "左侧边栏的「重置卡片位置」按钮已移除，统一收到「设置 → 功能 → 布局」里，避免横屏误触"
            )
        ),
        Entry(
            versionCode = 35,
            versionName = "2.13.0",
            title = "应用内更新 & 凭证外置",
            items = listOf(
                "应用内更新：启动时自动检查 GitHub 上的新版本，也可以到「设置 → 关于 → 检查更新」手动查；发现新版可直接下载并安装",
                "下载后三重校验：Release 摘要（sha256）、安装包签名必须与当前版本一致、版本号必须更高，任何一项不符都拒绝安装",
                "关闭更新的方式：点「稍后」下次启动还会提醒，点「跳过此版本」等下一个更高的版本再提示",
                "安装包不再内置 GitHub 令牌：公开下载的 APK 反编译也拿不到任何仓库权限",
                "云端功能改为在「用户中心 → 云端访问令牌」里填一次自己的 Token，只存本机；换机重装需要重新填",
                "Android 8.0+ 首次安装新版本会请求「安装未知应用」授权，授权后回到 App 再点安装即可"
            )
        ),
        Entry(
            versionCode = 34,
            versionName = "2.12.0",
            title = "代码审查修复：稳定性 & 数据安全",
            items = listOf(
                "修复升级后可能闪退：Room 迁移补齐列默认值（数据库升到 v3，自动保留全部旧成绩）",
                "自动备份更可靠：改为原子写入、原地覆盖，删除 / 重命名 / 导入 / 云端补入后都会重新备份；Android 8/9 补上存储权限与降级路径",
                "空格键：输入框里正常打空格，设置 / 排行 / 总评 / 用户页不再误触开表停表",
                "云端同步：切换账号不再丢同步，重登同账号不再漏拉旧成绩",
                "抽屉里每个列表的条数显示正确；重复导入同一份备份不再翻倍；删除成绩后最快纪录会重算",
                "云端成绩校验更严：限制用户名 / 列表名长度与字符，拒绝 0.10s 以下或 1 小时以上的异常成绩，排行榜只能删自己上传的记录"
            )
        ),
        Entry(
            versionCode = 33,
            versionName = "2.11.1",
            title = "署名修正",
            items = listOf(
                "关于页的撰稿人改为 @Boziwan，Deepseek 只作为所用模型标注，不再与作者并列"
            )
        ),
        Entry(
            versionCode = 32,
            versionName = "2.11.0",
            title = "安全加固 & 渲染优化",
            items = listOf(
                "移除 SSL 放宽校验，恢复系统默认证书校验",
                "Token 改由 local.properties 注入 BuildConfig，源码不再保存明文",
                "云端成绩分页拉满（per_page=100 循环翻页），不再受 500 条上限",
                "网络错误细分：断网 / 超时 / 401 / 403 限流分别提示",
                "排行榜过滤与用户统计移到 ViewModel 缓存，滚动重组更省",
                "低端机自动降模糊半径、关位移动效（天玑 6300 一类机型）",
                "Room 改为正规 Migration，不再整库清空"
            )
        ),
        Entry(
            versionCode = 31,
            versionName = "2.10.0",
            title = "新用户引导 & 更新日志",
            items = listOf(
                "第一次打开 App 会先引导你创建用户，头像 + 用户名，建完自动同步这个账号的云端成绩",
                "以后每次更新后进入 App，会弹一次本版本的更新内容，可以「确定」或「下次不再提醒」",
                "用户名即身份：换账号只拉自己的成绩，游客数据仍留在本机"
            )
        ),
        Entry(
            versionCode = 30,
            versionName = "2.9.0",
            title = "正式签名 & 鸿蒙卓易通适配",
            items = listOf(
                "APK 改为 v1 + v2 + v3 三套签名方案，修复部分安装器报「安装包无效」",
                "targetSdk 降到 34，适配卓易通等鸿蒙安卓容器",
                "修复云端成绩去重键不匹配导致的重复拉取，新增游客 / 水位 / 增量三道判定"
            )
        ),
        Entry(
            versionCode = 29,
            versionName = "2.8.0",
            title = "设置页重做 & 性能调节",
            items = listOf(
                "设置页改为「上方导航（外观 / 功能 / 关于）+ 下方内容」",
                "新增华丽 / 中等 / 低三档性能调节",
                "移除公式速记页"
            )
        )
    )

    fun forVersion(versionCode: Int): Entry? = entries.firstOrNull { it.versionCode == versionCode }
}
