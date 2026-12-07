import { describe, expect, it } from 'vitest';
import { renderSafeMarkdown, stripMarkdownToPreview } from '../src/utils/markdown.js';

describe('Safe Markdown & Mention Rendering', () => {
  it('neutralizes raw HTML and dangerous link schemes to prevent XSS', () => {
    const xss = '<script>alert(1)</script><img src=x onerror=alert(2)> [click](javascript:alert(3)) [file](file:///etc/passwd)';
    const html = renderSafeMarkdown(xss);

    expect(html).not.toContain('<script>');
    expect(html).not.toContain('<img');
    expect(html).not.toContain('<a ');
    expect(html).not.toContain('href="javascript:');
    expect(html).not.toContain('href="file:');
    expect(html).toContain('&lt;script&gt;');
  });

  it('renders GFM tables, strikethrough, code blocks, and safe external links', () => {
    const md = [
      '### 进度汇总',
      '**已完成** ~~旧方案~~ `main`',
      '',
      '| 模块 | 状态 |',
      '| --- | --- |',
      '| Web | 通过 |',
      '',
      '查看 [仓库](https://github.com/AI-BBM/jianqiao)'
    ].join('\n');
    const html = renderSafeMarkdown(md);

    expect(html).toContain('<h3>进度汇总</h3>');
    expect(html).toContain('<strong>已完成</strong>');
    expect(html).toContain('<s>旧方案</s>');
    expect(html).toContain('<code>main</code>');
    expect(html).toContain('<table>');
    expect(html).toContain('target="_blank"');
    expect(html).toContain('rel="noopener noreferrer"');
  });

  it('highlights @ mentions as pills while strictly skipping code spans, fenced blocks, links, and emails', () => {
    const text = [
      '请 @项目助手 和 @小旭 看一下 user@example.com 以及 https://example.com/@ignored',
      '行内代码 `@小旭` 不可高亮',
      '```js',
      '// @小旭 @Override',
      '```'
    ].join('\n');

    const html = renderSafeMarkdown(text, {
      knownMentionNames: ['项目助手', '小旭'],
      selfMentionNames: ['小旭']
    });

    expect(html).toContain('<span class="mention-pill">@项目助手</span>');
    expect(html).toContain('<span class="mention-pill mention-pill-self">@小旭</span>');
    expect(html).toContain('<code>@小旭</code>');
    expect(html).not.toContain('<code><span class="mention-pill');
    expect(html).toContain('// @小旭 @Override');
    expect(html).not.toContain('@ignored</span>');
  });

  it('strips Markdown cleanly for single-line room previews', () => {
    expect(stripMarkdownToPreview('### 进展 **已完成** [PR #59](https://github.com/AI-BBM/jianqiao) `dist/`')).toBe(
      '进展 已完成 PR #59 dist/'
    );
  });

  it('replaces choice fenced blocks with clean preview label instead of leaking raw JSON', () => {
    const raw = [
      '老板请选择：',
      '```choice',
      '{"title":"选择发布方式","mode":"single","options":["灰度","全量"]}',
      '```'
    ].join('\n');
    const preview = stripMarkdownToPreview(raw);
    expect(preview).toBe('老板请选择： [选择题] 选择发布方式');
    expect(preview).not.toContain('灰度');
    expect(preview).not.toContain('{');
  });
});
