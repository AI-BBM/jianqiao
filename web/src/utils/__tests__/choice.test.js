import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import {
  DEFAULT_CHOICE_TITLE,
  DEFAULT_NONE_LABEL,
  MAX_CHOICE_OPTIONS,
  buildChoiceStorageKey,
  createEmptyChoiceSelection,
  formatChoiceDraftBanner,
  formatChoiceReplyText,
  hasActiveChoiceSelection,
  inferChoiceAnswerFromMessages,
  loadStoredChoiceAnswer,
  parseChoiceJson,
  parseMessageChoiceSegments,
  replaceChoiceBlocksForPreview,
  saveStoredChoiceAnswer,
  toggleChoiceNone,
  toggleChoiceOption
} from '../choice.js';
import { stripMarkdownToPreview } from '../markdown.js';
import { getComposerActionMode } from '../navigation.js';

function createMemoryStorage() {
  const map = new Map();
  return {
    getItem(k) {
      return map.has(k) ? map.get(k) : null;
    },
    setItem(k, v) {
      map.set(k, String(v));
    },
    removeItem(k) {
      map.delete(k);
    }
  };
}

describe('Choice Protocol Parsing & Fallback', () => {
  it('parses standard single-select choice block with defaults and ignores allow_custom', () => {
    const raw = JSON.stringify({
      title: '选择优先落地方案',
      mode: 'single',
      allow_custom: true,
      allowCustom: true,
      options: [
        { id: 'A', label: '方案一：极速上线版', desc: '先上网页与桌面端' },
        { id: 'B', label: '方案二：三端同步版', description: '三端齐发' }
      ]
    });

    const spec = parseChoiceJson(raw);
    expect(spec).not.toBeNull();
    expect(spec.title).toBe('选择优先落地方案');
    expect(spec.rawTitle).toBe('选择优先落地方案');
    expect(spec.mode).toBe('single');
    expect(spec.allowNone).toBe(true);
    expect(spec.noneLabel).toBe(DEFAULT_NONE_LABEL);
    expect('allowCustom' in spec).toBe(false);
    expect('allow_custom' in spec).toBe(false);
    expect(spec.options).toEqual([
      { id: 'A', label: '方案一：极速上线版', desc: '先上网页与桌面端' },
      { id: 'B', label: '方案二：三端同步版', desc: '三端齐发' }
    ]);
  });

  it('supports shorthand string options, question alias, multi alias, explicit allow_none=false, and auto IDs', () => {
    const spec = parseChoiceJson(
      JSON.stringify({
        question: '请选择需要的功能',
        mode: 'multi',
        allow_none: false,
        options: ['夜间模式', { text: '快捷键截图' }, '   ', { title: '桌面通知' }]
      })
    );

    expect(spec).not.toBeNull();
    expect(spec.title).toBe('请选择需要的功能');
    expect(spec.mode).toBe('multiple');
    expect(spec.allowNone).toBe(false);
    expect(spec.options).toEqual([
      { id: 'A', label: '夜间模式', desc: '' },
      { id: 'B', label: '快捷键截图', desc: '' },
      { id: 'C', label: '桌面通知', desc: '' }
    ]);
  });

  it('defaults missing title to 请选择 and enforces MAX_CHOICE_OPTIONS cap', () => {
    const manyOptions = Array.from({ length: 30 }, (_, i) => `选项 ${i + 1}`);
    const spec = parseChoiceJson(JSON.stringify({ options: manyOptions }));

    expect(spec).not.toBeNull();
    expect(spec.title).toBe(DEFAULT_CHOICE_TITLE);
    expect(spec.rawTitle).toBe('');
    expect(spec.options).toHaveLength(MAX_CHOICE_OPTIONS);
    expect(spec.options[0].id).toBe('A');
    expect(spec.options[19].id).toBe('T');
  });

  it('returns null on invalid JSON, empty options, or non-object payloads', () => {
    expect(parseChoiceJson('{ invalid json')).toBeNull();
    expect(parseChoiceJson('[]')).toBeNull();
    expect(parseChoiceJson('"hello"')).toBeNull();
    expect(parseChoiceJson(JSON.stringify({ title: '空题', options: [] }))).toBeNull();
    expect(parseChoiceJson(JSON.stringify({ title: '全空白', options: ['  ', { label: '' }] }))).toBeNull();
  });

  it('splits mixed Markdown and multiple choice/jianqiao-choice blocks and degrades invalid blocks cleanly', () => {
    const msg = [
      '老板，请确认以下两项：',
      '',
      '```choice',
      JSON.stringify({ title: '第一题', options: ['甲', '乙'] }),
      '```',
      '',
      '中间说明文字',
      '',
      '```JIANQIAO-CHOICE',
      JSON.stringify({ title: '第二题', mode: 'multiple', options: ['一', '二', '三'] }),
      '```',
      '',
      '```choice',
      '{ broken json }',
      '```',
      '',
      '结尾补充'
    ].join('\n');

    const segments = parseMessageChoiceSegments(msg);
    expect(segments.filter((s) => s.type === 'choice')).toHaveLength(2);
    expect(segments[0]).toEqual({ type: 'markdown', content: '老板，请确认以下两项：' });
    expect(segments[1].type).toBe('choice');
    expect(segments[1].blockIndex).toBe(0);
    expect(segments[1].choice.title).toBe('第一题');

    expect(segments[2]).toEqual({ type: 'markdown', content: '中间说明文字' });
    expect(segments[3].type).toBe('choice');
    expect(segments[3].blockIndex).toBe(1);
    expect(segments[3].choice.title).toBe('第二题');

    // Invalid choice block degrades cleanly into markdown segment preserving raw fenced code block
    expect(segments[4].type).toBe('markdown');
    expect(segments[4].content).toContain('```choice\n{ broken json }\n```');
    expect(segments[4].content).toContain('结尾补充');
  });
});

describe('Choice Selection State Machine & Composer Plus-to-Send Coupling', () => {
  it('enforces single-select mutual exclusion, toggle-off deselection, and composer plus/send mode switching', () => {
    let sel = createEmptyChoiceSelection();
    expect(hasActiveChoiceSelection(sel)).toBe(false);
    expect(getComposerActionMode('', hasActiveChoiceSelection(sel))).toBe('plus');

    sel = toggleChoiceOption(sel, 'A', 'single');
    expect(sel).toEqual({ selectedIds: ['A'], selectedNone: false });
    expect(hasActiveChoiceSelection(sel)).toBe(true);
    expect(getComposerActionMode('', hasActiveChoiceSelection(sel))).toBe('send');

    sel = toggleChoiceOption(sel, 'B', 'single');
    expect(sel).toEqual({ selectedIds: ['B'], selectedNone: false });

    sel = toggleChoiceNone(sel, 'single');
    expect(sel).toEqual({ selectedIds: [], selectedNone: true });
    expect(getComposerActionMode('', hasActiveChoiceSelection(sel))).toBe('send');

    // Clicking selected "none" again deselects it and restores composer plus button
    sel = toggleChoiceNone(sel, 'single');
    expect(sel).toEqual({ selectedIds: [], selectedNone: false });
    expect(hasActiveChoiceSelection(sel)).toBe(false);
    expect(getComposerActionMode('', hasActiveChoiceSelection(sel))).toBe('plus');

    // Selecting then clicking the same regular option toggles it off
    sel = toggleChoiceOption(sel, 'A', 'single');
    sel = toggleChoiceOption(sel, 'A', 'single');
    expect(sel).toEqual({ selectedIds: [], selectedNone: false });
    expect(getComposerActionMode('', hasActiveChoiceSelection(sel))).toBe('plus');
  });

  it('enforces multi-select toggle, mutual exclusion with none, and restores plus mode when all unchecked', () => {
    let sel = createEmptyChoiceSelection();
    expect(getComposerActionMode('', hasActiveChoiceSelection(sel))).toBe('plus');

    sel = toggleChoiceOption(sel, 'A', 'multiple');
    expect(sel).toEqual({ selectedIds: ['A'], selectedNone: false });
    expect(getComposerActionMode('', hasActiveChoiceSelection(sel))).toBe('send');

    sel = toggleChoiceOption(sel, 'C', 'multiple');
    expect(sel).toEqual({ selectedIds: ['A', 'C'], selectedNone: false });

    // Selecting "none" clears all regular options
    sel = toggleChoiceNone(sel, 'multiple');
    expect(sel).toEqual({ selectedIds: [], selectedNone: true });
    expect(getComposerActionMode('', hasActiveChoiceSelection(sel))).toBe('send');

    // Selecting a regular option automatically clears "none"
    sel = toggleChoiceOption(sel, 'B', 'multiple');
    expect(sel).toEqual({ selectedIds: ['B'], selectedNone: false });

    // Unchecking the last selected option restores composer plus button when input text is empty
    sel = toggleChoiceOption(sel, 'B', 'multiple');
    expect(sel).toEqual({ selectedIds: [], selectedNone: false });
    expect(hasActiveChoiceSelection(sel)).toBe(false);
    expect(getComposerActionMode('', hasActiveChoiceSelection(sel))).toBe('plus');
    // Still 'send' if composer textarea has text
    expect(getComposerActionMode('补充一下', hasActiveChoiceSelection(sel))).toBe('send');
  });
});

describe('Choice Reply Formatting, Composer Banner & History/Storage Restoration', () => {
  const singleChoice = parseChoiceJson(
    JSON.stringify({
      title: '选择部署节奏',
      mode: 'single',
      options: [
        { id: 'A', label: '先上网页版' },
        { id: 'B', label: '三端齐发' }
      ]
    })
  );

  const multiChoice = parseChoiceJson(
    JSON.stringify({
      title: '需要支持的端',
      mode: 'multiple',
      none_label: '暂不需要',
      options: [
        { id: 'A', label: 'Web 网页端' },
        { id: 'B', label: 'Windows 桌面端' },
        { id: 'C', label: 'Android 端' }
      ]
    })
  );

  it('formats standard reply text with and without supplementary note', () => {
    expect(formatChoiceReplyText(singleChoice, { selectedIds: ['A'], selectedNone: false })).toBe(
      '> [选择题] 选择部署节奏\n\n已选择：A. 先上网页版'
    );

    expect(formatChoiceReplyText(singleChoice, { selectedIds: [], selectedNone: true })).toBe(
      '> [选择题] 选择部署节奏\n\n已选择：以上都不选'
    );

    expect(formatChoiceReplyText(singleChoice, { selectedIds: [], selectedNone: true }, '我希望改成弹窗形式')).toBe(
      '> [选择题] 选择部署节奏\n\n已选择：以上都不选\n补充说明：我希望改成弹窗形式'
    );

    expect(formatChoiceReplyText(multiChoice, { selectedIds: ['C', 'A'], selectedNone: false })).toBe(
      '> [选择题] 需要支持的端\n\n已选择（多选）：\n- A. Web 网页端\n- C. Android 端'
    );

    expect(formatChoiceReplyText(multiChoice, { selectedIds: ['C', 'A'], selectedNone: false }, '优先网页端')).toBe(
      '> [选择题] 需要支持的端\n\n已选择（多选）：\n- A. Web 网页端\n- C. Android 端\n补充说明：优先网页端'
    );
  });

  it('formats compact composer draft banner for single, multi, and none selections', () => {
    expect(
      formatChoiceDraftBanner({
        choice: singleChoice,
        selection: { selectedIds: ['A'], selectedNone: false }
      })
    ).toBe('已选 [选择题] 选择部署节奏：A. 先上网页版');

    expect(
      formatChoiceDraftBanner({
        choice: multiChoice,
        selection: { selectedIds: ['C', 'A'], selectedNone: false }
      })
    ).toBe('已选 [选择题] 需要支持的端：A、C（已选 2 项）');

    expect(
      formatChoiceDraftBanner({
        choice: singleChoice,
        selection: { selectedIds: [], selectedNone: true }
      })
    ).toBe('已选 [选择题] 选择部署节奏：以上都不选');
  });

  it('infers answered state from historical replies including supplementary notes and uses latest after re-selection', () => {
    const messages = [
      { id: 100, content: '```choice\n...\n```' },
      { id: 101, reply_to_id: 100, content: '> [选择题] 选择部署节奏\n\n已选择：A. 先上网页版' },
      {
        id: 102,
        refer_msg_id: 100,
        content: '> [选择题] 选择部署节奏\n\n已选择：B. 三端齐发\n补充说明：尽量本周完成'
      }
    ];

    const inferred = inferChoiceAnswerFromMessages(messages, 100, singleChoice);
    expect(inferred).toEqual({
      selectedIds: ['B'],
      selectedNone: false,
      replyMsgId: 102
    });

    const multiMessages = [
      { id: 200, content: '...' },
      {
        id: 201,
        reply_to_id: 200,
        content: '> [选择题] 需要支持的端\n\n已选择（多选）：\n- A. Web 网页端\n- C. Android 端\n补充说明：先网页'
      }
    ];
    expect(inferChoiceAnswerFromMessages(multiMessages, 200, multiChoice)).toEqual({
      selectedIds: ['A', 'C'],
      selectedNone: false,
      replyMsgId: 201
    });

    const reselectedNone = [
      ...multiMessages,
      {
        id: 202,
        reply_to_id: 200,
        content: '> [选择题] 需要支持的端\n\n已选择：暂不需要\n补充说明：先不做'
      }
    ];
    expect(inferChoiceAnswerFromMessages(reselectedNone, 200, multiChoice)).toEqual({
      selectedIds: [],
      selectedNone: true,
      replyMsgId: 202
    });
  });

  it('persists and restores answered state in localStorage with key isolation', () => {
    const storage = createMemoryStorage();
    const key = buildChoiceStorageKey('room_tok', 100, 0);
    saveStoredChoiceAnswer(storage, key, { selectedIds: ['A'], selectedNone: false });

    const restored = loadStoredChoiceAnswer(storage, key, singleChoice);
    expect(restored).toEqual({ selectedIds: ['A'], selectedNone: false });

    const key2 = buildChoiceStorageKey('room_tok', 101, 0);
    saveStoredChoiceAnswer(storage, key2, { selectedIds: ['Z'], selectedNone: false });
    expect(loadStoredChoiceAnswer(storage, key2, singleChoice)).toBeNull();
  });
});

describe('Preview Sanitization for Choice Blocks', () => {
  it('sanitizes choice blocks in stripMarkdownToPreview without leaking JSON source', () => {
    const msg = [
      '请确认方案：',
      '',
      '```choice',
      JSON.stringify({
        title: '选择优先落地方案',
        mode: 'single',
        options: ['方案一', '方案二']
      }),
      '```'
    ].join('\n');

    const preview = stripMarkdownToPreview(msg);
    expect(preview).toBe('请确认方案： [选择题] 选择优先落地方案');
    expect(preview).not.toContain('{');
    expect(preview).not.toContain('options');
    expect(preview).not.toContain('single');

    const untitled = ['```jianqiao-choice', JSON.stringify({ options: ['A', 'B'] }), '```'].join('\n');
    expect(stripMarkdownToPreview(untitled)).toBe('[选择题]');
    expect(replaceChoiceBlocksForPreview(untitled).trim()).toBe('[选择题]');
  });
});

describe('ChoiceCard & ChatWorkspace Security and UX Contract', () => {
  const thisDir = path.dirname(fileURLToPath(import.meta.url));
  const choiceCardPath = path.resolve(thisDir, '../../components/ChoiceCard.vue');
  const workspacePath = path.resolve(thisDir, '../../components/ChatWorkspace.vue');
  const shellPath = path.resolve(thisDir, '../../components/ChatShellApp.vue');

  it('ChoiceCard uses pure text interpolation (no v-html), no custom input, and no internal submit button', () => {
    const src = fs.readFileSync(choiceCardPath, 'utf8');
    expect(src).not.toContain('v-html');
    expect(src).not.toMatch(/<input\b/i);
    expect(src).not.toMatch(/<textarea\b/i);
    expect(src).not.toContain('确认提交');
    expect(src).toContain('✓ 已回复');
    expect(src).toContain('重选');
  });

  it('ChatWorkspace links choice draft banner and composer plus-to-send mode, and ChatShellApp sanitizes notifications', () => {
    const ws = fs.readFileSync(workspacePath, 'utf8');
    expect(ws).toContain('id="choiceDraftBanner"');
    expect(ws).toContain('id="clearChoiceDraftBtn"');
    expect(ws).toContain('getComposerActionMode(draft.value, hasPendingChoiceDraft.value)');
    expect(ws).toContain('replyToId: replyId');

    const shell = fs.readFileSync(shellPath, 'utf8');
    expect(shell).toContain('stripMarkdownToPreview(msg.content');
  });
});
