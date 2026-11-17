// 表情与表情包素材库（纯前端内置，无外部图片依赖）。消息里只存 "pack:序号"。
export const EMOJI_GROUPS: { name: string; icon: string; list: string[] }[] = [
  { name: '笑脸', icon: '😀', list: '😀 😃 😄 😁 😆 😅 🤣 😂 🙂 🙃 😉 😊 😇 🥰 😍 🤩 😘 😗 😚 😋 😛 😜 🤪 😝 🤗 🤭 🤫 🤔 🤐 🤨 😐 😑 😶 😏 😒 🙄 😬 😌 😔 😪 😴 😷 🤒 🤕 🤢 🤧 🥵 🥶 😵 🤯 🤠 😎 🤓 🧐 😕 😟 🙁 😮 😲 😳 🥺 😦 😧 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠 🤬'.split(' ') },
  { name: '手势', icon: '👍', list: '👍 👎 👌 ✌️ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 ☝️ ✋ 🤚 🖐 🖖 👋 🤝 👏 🙌 👐 🙏 💪 ✍️ 🤳 🫡 🫶 🤲'.split(' ') },
  { name: '爱心', icon: '❤️', list: '❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝 💯 💢 💥 💫 💦 💨 🕳 💬 💭'.split(' ') },
  { name: '动物', icon: '🐶', list: '🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🙈 🙉 🙊 🐔 🐧 🐦 🐤 🦆 🦅 🦉 🐺 🐴 🦄 🐝 🐛 🦋 🐌 🐞 🐢 🐍 🐙 🦀 🐠 🐬 🐳'.split(' ') },
  { name: '食物', icon: '🍔', list: '🍎 🍊 🍋 🍌 🍉 🍇 🍓 🍒 🍑 🥭 🍍 🥝 🍅 🥑 🌽 🥕 🍞 🧀 🍗 🍖 🍔 🍟 🍕 🌭 🌮 🍜 🍝 🍣 🍱 🍙 🍚 🍰 🎂 🍩 🍪 🍫 🍦 ☕ 🍵 🍺 🍻 🥂 🍷'.split(' ') },
  { name: '办公', icon: '📦', list: '📦 🚚 🚛 ✈️ 🚢 🏭 🏢 🏬 📌 📍 📎 📝 📋 📊 📈 📉 📅 🕒 ⏰ ⏳ 💰 💵 💳 🧾 🔧 🔨 ⚙️ 🔑 🔒 🔓 💡 🔥 ⭐ 🌟 ✅ ❌ ⚠️ ❓ ❗ 🚀 🎯 🏆 🎉 🎊 🎁 ☀️ 🌙 🌈'.split(' ') },
]

export interface Sticker { id: string; emoji: string; text: string; bg: string }
export interface StickerPack { key: string; name: string; icon: string; items: Sticker[] }

function pack(key: string, name: string, icon: string, bg: string, rows: [string, string][]): StickerPack {
  return { key, name, icon, items: rows.map(([emoji, text], i) => ({ id: `${key}:${i}`, emoji, text, bg })) }
}

export const STICKER_PACKS: StickerPack[] = [
  pack('work', '打工人', '💼', 'linear-gradient(145deg,#dbe7ff,#f0e6ff)', [
    ['😭', '我太难了'], ['🫡', '收到收到'], ['💪', '冲冲冲'], ['😴', '好困啊'], ['🤝', '合作愉快'], ['👌', '没问题'],
    ['🙏', '拜托了'], ['🔥', '加班中'], ['☕', '续命咖啡'], ['🎉', '下班啦'], ['🤯', '头大'], ['😎', '稳了'],
  ]),
  pack('scm', '供应链', '📦', 'linear-gradient(145deg,#d9f5ee,#dbeafe)', [
    ['📦', '已发货'], ['🚚', '在路上'], ['🏭', '生产中'], ['✅', '已确认'], ['💰', '已付款'], ['🧾', '发票到了'],
    ['⏳', '再等等'], ['⚠️', '有风险'], ['🔍', '质检中'], ['📈', '销量涨了'], ['📉', '库存告急'], ['🚀', '加急处理'],
  ]),
  pack('daily', '日常', '😀', 'linear-gradient(145deg,#fff0d9,#ffe1e6)', [
    ['😂', '笑死我了'], ['🥰', '爱你哟'], ['😘', '么么哒'], ['🤔', '让我想想'], ['😡', '生气了'], ['😱', '吓一跳'],
    ['🥺', '求求你'], ['👍', '点赞'], ['👏', '鼓掌'], ['😅', '尴尬不失礼貌'], ['🙄', '无语'], ['🤗', '抱抱'],
  ]),
  pack('pet', '萌宠', '🐶', 'linear-gradient(145deg,#e6f7e0,#fff6d6)', [
    ['🐶', '汪！'], ['🐱', '喵~'], ['🐰', '乖巧'], ['🐼', '国宝'], ['🐷', '干饭'], ['🐸', '呱'],
    ['🐵', '捂脸'], ['🦊', '狡猾'], ['🐔', '咯咯哒'], ['🐧', '企鹅'], ['🦄', '独角兽'], ['🐢', '慢慢来'],
  ]),
]

export function findSticker(id: string): Sticker | null {
  const [k] = String(id || '').split(':')
  const p = STICKER_PACKS.find(x => x.key === k)
  return p?.items.find(x => x.id === id) || null
}
