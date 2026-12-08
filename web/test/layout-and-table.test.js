import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';

const thisDir = path.dirname(fileURLToPath(import.meta.url));
const webSrc = path.resolve(thisDir, '../src');

const legacyCss = () => fs.readFileSync(path.join(webSrc, 'styles', 'legacy.css'), 'utf8');
const markdownCss = () => fs.readFileSync(path.join(webSrc, 'styles', 'markdown.css'), 'utf8');
const tokensCss = () => fs.readFileSync(path.join(webSrc, 'styles', 'tokens.css'), 'utf8');
const chatShellVue = () => fs.readFileSync(path.join(webSrc, 'components', 'ChatShellApp.vue'), 'utf8');

describe('Desktop Full-Width Layout, Outer Scroll Lock & Markdown Table Typography (Issue #182)', () => {
  it('removes 1280px boxed centering on .chat-app so wide desktop viewports fill 100% edge-to-edge', () => {
    const css = legacyCss();

    expect(css).not.toMatch(/max-width:\s*1280px/);
    expect(css).not.toMatch(/margin:\s*12px\s+auto/);
    expect(css).not.toMatch(/height:\s*calc\(100dvh\s*-\s*24px\)/);

    const chatAppBlock = css.match(/\.chat-app\s*\{[\s\S]*?\}/)?.[0] || '';
    expect(chatAppBlock).toMatch(/width:\s*100%/);
    expect(chatAppBlock).toMatch(/max-width:\s*none/);
    expect(chatAppBlock).toMatch(/height:\s*100dvh/);
    expect(chatAppBlock).toMatch(/margin:\s*0/);
    expect(chatAppBlock).toMatch(/border-radius:\s*0/);
    expect(chatAppBlock).toMatch(/border:\s*none/);
    expect(chatAppBlock).toMatch(/box-shadow:\s*none/);
  });

  it('locks outer html/body/#app overflow strictly for chat shell without breaking landing page scrolling', () => {
    const css = legacyCss();
    const tokens = tokensCss();
    const shell = chatShellVue();

    // Dual-guard outer scroll lock via .is-chat-shell class and :has(.chat-app)
    expect(css).toContain('html.is-chat-shell');
    expect(css).toContain('body.is-chat-shell');
    expect(css).toContain('html.is-chat-shell #app');
    expect(css).toContain('html:has(.chat-app)');
    expect(css).toMatch(/html\.is-chat-shell[\s\S]*?\{[\s\S]*?height:\s*100%;[\s\S]*?overflow:\s*hidden;[\s\S]*?margin:\s*0;[\s\S]*?\}/);

    // tokens.css must NOT globally lock overflow: hidden on bare html/body/#app (protects landing page /)
    const rootBlock = tokens.match(/html,\s*body,\s*#app\s*\{[\s\S]*?\}/)?.[0] || '';
    expect(rootBlock).not.toMatch(/overflow:\s*hidden/);

    // ChatShellApp.vue toggles is-chat-shell on documentElement & body and cleans up on unmount
    expect(shell).toContain("classList?.toggle('is-chat-shell'");
    expect(shell).toMatch(/onBeforeUnmount\([\s\S]*?syncChatShellViewportLock\(false\)/);
  });

  it('widens desktop message rows to 92% with strict bubble/column containment and comfortable desktop padding', () => {
    const css = legacyCss();

    const msgRowBlock = css.match(/\.msg-row\s*\{[\s\S]*?\}/)?.[0] || '';
    expect(msgRowBlock).toMatch(/max-width:\s*92%/);

    const msgColBlock = css.match(/\.msg-col\s*\{[\s\S]*?\}/)?.[0] || '';
    expect(msgColBlock).toMatch(/min-width:\s*0/);
    expect(msgColBlock).toMatch(/max-width:\s*calc\(100%\s*-\s*48px\)/);

    const msgBubbleBlock = css.match(/\.msg-bubble\s*\{[\s\S]*?\}/)?.[0] || '';
    expect(msgBubbleBlock).toMatch(/max-width:\s*100%/);
    expect(msgBubbleBlock).toMatch(/min-width:\s*0/);

    // Desktop (>= 769px) message padding is expanded while mobile (<= 768px) retains 88% row cap
    expect(css).toMatch(/@media\s*\(min-width:\s*769px\)[\s\S]*?\.chat-messages\s*\{[\s\S]*?padding:\s*16px\s+24px;/);
    expect(css).toMatch(/@media\s*\(max-width:\s*768px\)[\s\S]*?\.msg-row\s*\{[\s\S]*?max-width:\s*88%;/);
  });

  it('prevents mid-word/IP/metric breaks in Markdown tables while preserving smooth horizontal scroll on mobile', () => {
    const css = markdownCss();

    const mdBodyBlock = css.match(/\.md-body\s*\{[\s\S]*?\}/)?.[0] || '';
    expect(mdBodyBlock).toMatch(/max-width:\s*100%/);
    expect(mdBodyBlock).toMatch(/min-width:\s*0/);

    const tableBlock = css.match(/\.md-body\s+table\s*\{[\s\S]*?\}/)?.[0] || '';
    expect(tableBlock).toMatch(/display:\s*block/);
    expect(tableBlock).toMatch(/width:\s*max-content/);
    expect(tableBlock).toMatch(/max-width:\s*100%/);
    expect(tableBlock).toMatch(/overflow-x:\s*auto/);

    const thBlocks = Array.from(css.matchAll(/\.md-body\s+th\s*\{[\s\S]*?\}/g), (m) => m[0]).join('\n');
    expect(thBlocks).toMatch(/white-space:\s*nowrap/);

    const tdBlocks = Array.from(css.matchAll(/\.md-body\s+td\s*\{[\s\S]*?\}/g), (m) => m[0]).join('\n');
    expect(tdBlocks).toMatch(/overflow-wrap:\s*break-word/);
    expect(tdBlocks).toMatch(/word-break:\s*normal/);

    expect(css).toMatch(/\.md-body\s+td\s+code[\s\S]*?\{[\s\S]*?white-space:\s*nowrap;/);
  });
});
