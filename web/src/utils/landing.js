/**
 * Official Jianqiao landing page domain helpers, live version loader, and structured copy.
 * Strictly external-facing copy: zero internal architecture, bus, vendor, or model references.
 */

export const ANDROID_DOWNLOAD_PATH = '/download/android';
export const DESKTOP_DOWNLOAD_PATH = '/download/desktop';
export const CLIENT_VERSION_ENDPOINT = '/api/client/version';
export const DEFAULT_PUBLIC_ORIGIN = 'https://chat.aibbm.cn';

export const LANDING_PAGE_TITLE = '舰桥 · 专注项目协作与交付的多端实时工作台';
export const APP_PAGE_TITLE = '舰桥';

export const DEFAULT_CLIENT_VERSIONS = Object.freeze({
  android: Object.freeze({
    version: 'v2.4.6',
    versionCode: 16,
    downloadPath: ANDROID_DOWNLOAD_PATH,
    sha256: '',
    releaseNotes: '支持相册级高清原图局部放大、多列宽表格原生横滑与全屏看表、微信式多会话置顶。'
  }),
  desktop: Object.freeze({
    version: 'v2.4.1',
    downloadPath: DESKTOP_DOWNLOAD_PATH,
    sha256: '',
    releaseNotes: 'NSIS 一键安装、独立系统托盘常驻、登录紧凑小窗自动展开宽屏协作主窗。'
  })
});

export function formatVersionTag(raw, fallback = '') {
  const cleaned = String(raw ?? '').trim();
  if (!cleaned) return fallback;
  return /^v/i.test(cleaned) ? `v${cleaned.slice(1)}` : `v${cleaned}`;
}

export function normalizeSha256(raw) {
  const cleaned = String(raw ?? '').trim().toLowerCase();
  if (!cleaned) return '';
  return /^[a-f0-9]{64}$/.test(cleaned) ? cleaned : cleaned;
}

export function normalizeClientVersionPayload(payload) {
  const src = payload && typeof payload === 'object' ? payload : {};
  const rawAndroid = src.android && typeof src.android === 'object' ? src.android : {};
  const rawDesktop = src.desktop && typeof src.desktop === 'object' ? src.desktop : {};

  const androidVersion = formatVersionTag(
    rawAndroid.version_name ?? rawAndroid.version,
    DEFAULT_CLIENT_VERSIONS.android.version
  );
  const androidCodeNum = Number(rawAndroid.version_code);
  const androidVersionCode =
    Number.isFinite(androidCodeNum) && androidCodeNum > 0
      ? androidCodeNum
      : DEFAULT_CLIENT_VERSIONS.android.versionCode;
  const androidNotes =
    String(rawAndroid.release_notes ?? '').trim() || DEFAULT_CLIENT_VERSIONS.android.releaseNotes;

  const desktopVersion = formatVersionTag(
    rawDesktop.version ?? rawDesktop.version_name,
    DEFAULT_CLIENT_VERSIONS.desktop.version
  );
  const desktopNotes =
    String(rawDesktop.release_notes ?? '').trim() || DEFAULT_CLIENT_VERSIONS.desktop.releaseNotes;

  return {
    android: {
      version: androidVersion,
      versionCode: androidVersionCode,
      downloadPath: ANDROID_DOWNLOAD_PATH,
      sha256: normalizeSha256(rawAndroid.sha256),
      releaseNotes: androidNotes
    },
    desktop: {
      version: desktopVersion,
      downloadPath: DESKTOP_DOWNLOAD_PATH,
      sha256: normalizeSha256(rawDesktop.sha256),
      releaseNotes: desktopNotes
    }
  };
}

export async function fetchClientVersion({
  fetchImpl = typeof fetch !== 'undefined' ? fetch : null,
  endpoint = CLIENT_VERSION_ENDPOINT,
  timeoutMs = 6000
} = {}) {
  const fallback = normalizeClientVersionPayload(null);
  if (typeof fetchImpl !== 'function') {
    return { data: fallback, source: 'fallback', error: 'fetch unavailable' };
  }

  const controller = typeof AbortController !== 'undefined' ? new AbortController() : null;
  const timer =
    controller && timeoutMs > 0 ? setTimeout(() => controller.abort(), timeoutMs) : null;

  try {
    const resp = await fetchImpl(endpoint, {
      method: 'GET',
      headers: { Accept: 'application/json' },
      cache: 'no-cache',
      signal: controller ? controller.signal : undefined
    });
    if (!resp || !resp.ok) {
      return {
        data: fallback,
        source: 'fallback',
        error: `HTTP ${resp ? resp.status : 'unknown'}`
      };
    }
    const json = await resp.json();
    const hasLiveData = Boolean(
      json &&
        typeof json === 'object' &&
        (json.android || json.desktop)
    );
    return {
      data: normalizeClientVersionPayload(json),
      source: hasLiveData ? 'live' : 'fallback',
      error: hasLiveData ? '' : 'empty payload'
    };
  } catch (err) {
    return {
      data: fallback,
      source: 'fallback',
      error: err?.message || 'network error'
    };
  } finally {
    if (timer) clearTimeout(timer);
  }
}

export function buildAndroidDownloadAbsoluteUrl(origin) {
  const raw = String(origin ?? '').trim();
  if (/^https?:\/\/[^/\s]+/i.test(raw)) {
    return `${raw.replace(/\/+$/, '')}${ANDROID_DOWNLOAD_PATH}`;
  }
  return `${DEFAULT_PUBLIC_ORIGIN}${ANDROID_DOWNLOAD_PATH}`;
}

export const HERO_PREVIEW_ROOMS = Object.freeze([
  {
    id: 'park',
    title: '华东智慧园区一期交付',
    preview: '林工：已上传 v2.4.6 联调清单与排期表',
    time: '10:18',
    unread: 2,
    pinned: true,
    active: true,
    avatar: '园',
    avatarBg: '#07C160'
  },
  {
    id: 'supply',
    title: '供应链小程序定制群',
    preview: '周经理：结算导出字段核对通过',
    time: '09:42',
    unread: 0,
    pinned: true,
    active: false,
    avatar: '供',
    avatarBg: '#2563EB'
  },
  {
    id: 'qa',
    title: '移动端验收与实机测试',
    preview: '陈工：高清图表缩放与横滑表格均正常',
    time: '昨天',
    unread: 0,
    pinned: false,
    active: false,
    avatar: '测',
    avatarBg: '#D97706'
  }
]);

export const FEATURE_HIGHLIGHTS = Object.freeze([
  {
    id: 'sync',
    icon: 'devices',
    title: '四端实时同频与多会话置顶',
    description:
      'Windows 桌面端、Android 原生应用、浏览器与 iPhone 主屏幕实时同步未读数与消息记录。支持多项目手动置顶，后置顶自动排在最上方，重要交付不再被新消息淹没。'
  },
  {
    id: 'viewer',
    icon: 'table',
    title: '相册级原图放大与宽表格全屏看表',
    description:
      '需求原型图、架构设计图支持高清局部放大，细节清晰不发糊。多列排期表与数据对账表自动适配横向滑动与一键全屏查看，手机端也能顺畅核对每一列数据。'
  },
  {
    id: 'access',
    icon: 'key',
    title: '专属项目链接直连与扫码极简登录',
    description:
      '无需繁琐注册流程，凭项目专属链接配合手机号验证码即可绑定进入。电脑端支持手机扫一扫一键登录，单项目成员打开即进入沉浸式宽屏对话界面。'
  },
  {
    id: 'files',
    icon: 'folder',
    title: '全格式工程文件原样收发与在线预览',
    description:
      '支持图片、PDF 方案书、Word 文档、压缩包、代码片段与语音文件原样上传下载。关键交付件随对话沉淀归档，历史版本随时检索回溯不丢失。'
  }
]);

export const TAGLINE_SEGMENTS = Object.freeze([
  '项目沟通、',
  '原型评审、',
  '排期对账与成品交付，',
  '从此不必在多个软件之间反复切换。',
  '打开舰桥，',
  '无论身处电脑前还是通勤路上，',
  '每一条关键进展都清晰可查、',
  '四端实时同频直达。'
]);

export const GUIDE_TABS = Object.freeze([
  {
    id: 'first-login',
    label: '首次登录入门',
    summary: '首次加入项目仅需 30 秒，完成手机号验证后自动记住已加入的全部项目。',
    steps: [
      {
        step: '01',
        title: '获取专属项目链接',
        detail: '联系您的项目对接人获取专属房间链接（格式为 chat.aibbm.cn/r/项目编号），也可直接打开网页版在登录页粘贴该链接。'
      },
      {
        step: '02',
        title: '手机号验证码安全绑定',
        detail: '输入常用手机号并填写短信验证码完成登录。首次进入时按提示填写您的称呼（例如「王工」或「李经理」），便于群内准确提及。'
      },
      {
        step: '03',
        title: '开始实时项目协作',
        detail: '登录后自动进入对应项目会话；当您参与多个项目时，左侧自动展示清爽会话列表，可随时切换并置顶重点项目。'
      }
    ]
  },
  {
    id: 'windows',
    label: 'Windows 桌面端',
    summary: '适合日常办公高频使用，拥有独立系统托盘提醒与桌面级宽屏体验。',
    steps: [
      {
        step: '01',
        title: '下载并运行安装程序',
        detail: '在上方下载专区点击「下载 Windows 安装包 (EXE)」，双击运行向导即可一键完成安装，并在桌面生成快捷方式。'
      },
      {
        step: '02',
        title: '手机扫码或短信验证码登录',
        detail: '启动桌面端后呈现紧凑登录窗口，使用已登录的安卓客户端扫一扫即可秒速登录，也支持直接使用手机号短信验证进入。'
      },
      {
        step: '03',
        title: '自动展开宽屏并常驻托盘',
        detail: '登录成功后窗口自动展开为宽屏工作台。关闭窗口时默认最小化至右下角系统托盘，新消息实时弹出桌面通知不遗漏。'
      }
    ]
  },
  {
    id: 'android',
    label: 'Android 手机端',
    summary: '原生安卓体验，支持后台长连接推送、高清看图与宽表格横滑全屏查看。',
    steps: [
      {
        step: '01',
        title: '扫码或直链安装 APK',
        detail: '用手机浏览器扫描上方二维码或点击「下载安卓 APK」，系统提示安全安装时选择允许来自此来源的应用即可完成安装。'
      },
      {
        step: '02',
        title: '开启通知与厂商后台保活',
        detail: '打开应用并允许通知权限后，进入「配置 → 后台保活与电池优化」，按小米、华为、OPPO、vivo 向导放行自启动与无限制省电策略。'
      },
      {
        step: '03',
        title: '顺手掌握移动端高频手势',
        detail: '长按会话即可确认置顶或取消置顶；点击图片支持双指无损放大细节；遇到多列宽表格可左右滑动或点击右上角进入全屏看表。'
      }
    ]
  },
  {
    id: 'iphone',
    label: 'iPhone 主屏幕',
    summary: '无需等待应用商店审核，通过系统 Safari 添加至主屏幕即可获得接近原生的全屏体验。',
    steps: [
      {
        step: '01',
        title: '使用系统 Safari 打开网页版',
        detail: '在 iPhone 或 iPad 上启动系统自带的 Safari 浏览器，访问 chat.aibbm.cn/app 并完成登录。'
      },
      {
        step: '02',
        title: '点击底部分享图标',
        detail: '点击 Safari 底部工具栏中央的「分享」按钮（带向上箭头的方框图标），向下滑动展开操作列表。'
      },
      {
        step: '03',
        title: '选择「添加到主屏幕」',
        detail: '点击「添加到主屏幕」并确认名称「舰桥」，此后从桌面图标启动即为独立全屏工作台，界面清爽无地址栏遮挡。'
      }
    ]
  },
  {
    id: 'tips',
    label: '日常高效技巧',
    summary: '用好置顶、提及、引用与深色外观，让长周期项目沟通始终条理分明。',
    steps: [
      {
        step: '01',
        title: '多会话置顶与新消息自动上浮',
        detail: '桌面端右键会话或点击悬停置顶按钮、手机端长按会话即可置顶；支持同时置顶多个项目，后置顶的始终排在最顶部，普通会话按最新消息实时上浮。'
      },
      {
        step: '02',
        title: '@ 成员提及与消息引用回复',
        detail: '在输入框键入 @ 可快速选择项目成员并触发醒目高亮提醒；对具体条款或截图发起引用回复，多人并行讨论时上下文依然一目了然。'
      },
      {
        step: '03',
        title: '浅色、深色与跟随系统三态外观',
        detail: '在「配置 → 外观」或官网顶部一键切换浅色与深色模式，也可设置为跟随系统自动切换，夜间加班看文档与代码更加护眼。'
      }
    ]
  }
]);

export const FAQ_ITEMS = Object.freeze([
  {
    id: 'room-link',
    question: '首次登录时为什么提示输入专属项目链接？',
    answer:
      '舰桥采用按项目隔离的私有协作机制，每个定制项目拥有独立的加密访问链接。首次登录填写项目链接并完成手机号绑定后，系统会自动记住您已加入的所有项目，后续在电脑或手机登录无需重复输入链接。'
  },
  {
    id: 'android-unknown-source',
    question: '安卓手机下载 APK 安装时提示「未知来源应用」安全吗？',
    answer:
      '安全。由于舰桥安卓端通过官网直链高速分发、暂未上架第三方商业应用商店，安卓系统会对浏览器下载的安装包弹出常规提醒。您可以在本页下载卡片展开查看官方 SHA-256 校验值核对文件完整性，放心允许安装。'
  },
  {
    id: 'android-keepalive',
    question: '小米、华为或 OPPO 手机切到后台后收不到实时提醒怎么办？',
    answer:
      '国产安卓系统默认会在锁屏或后台清理常驻进程。请进入舰桥安卓端「配置 → 后台保活与电池优化」，按内置的一键跳转向导将电池策略设为「无限制」并开启「允许自启动」与锁屏通知，即可在后台稳定实时接收新消息。'
  },
  {
    id: 'auto-update',
    question: '后续舰桥发布新版本时，需要每次回到官网重新下载吗？',
    answer:
      '不需要。网页版与 iPhone 主屏幕版刷新即自动同步最新功能；Windows 桌面端与 Android 客户端均内置安全版本检测与校验更新机制，有新版本时可直接在应用内一键升级。'
  },
  {
    id: 'iphone-support',
    question: '使用 iPhone 或 iPad 可以顺畅使用舰桥吗？',
    answer:
      '可以。舰桥针对 iOS 设备的安全区、手势返回与触控体验做了专项适配。使用系统 Safari 打开网页版并「添加到主屏幕」后，即可像独立 App 一样全屏运行、流畅查看高清图表与工程文件。'
  },
  {
    id: 'multi-pin',
    question: '我同时参与好几个项目，如何避免重要项目的消息被刷下去？',
    answer:
      '您可以将当前重点推进的多个项目全部设为置顶。桌面端支持右键菜单或悬停置顶图标操作，安卓端支持长按会话确认置顶。所有置顶项目固定停留在列表顶部，且后置顶的排在早置顶的上方，方便您随时调整优先级。'
  },
  {
    id: 'privacy',
    question: '我们在舰桥里发送的设计图、合同文档和聊天记录安全吗？',
    answer:
      '全站通信与文件传输全程采用 HTTPS 加密通道，每个项目房间严格执行成员鉴权与数据隔离，未获项目链接与身份验证的外部访客无法访问任何聊天记录或附件内容。'
  },
  {
    id: 'desktop-login',
    question: '在公司电脑上使用 Windows 桌面端，哪种登录方式最方便？',
    answer:
      '推荐在安装桌面端后使用已登录的安卓客户端「扫一扫」直接确认登录，省去每次输入短信验证码的步骤；如果身边未安装手机端，也可以直接在桌面端输入手机号接收验证码登录。'
  }
]);

