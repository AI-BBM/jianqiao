import { describe, expect, it } from 'vitest';
import { createMemoryHistory } from 'vue-router';
import { createAppRouter } from '../src/router.js';

describe('Vue Router Navigation Regression (/app redirect loop fix)', () => {
  async function navigate(path) {
    const router = createAppRouter(createMemoryHistory('/'));
    await router.push(path);
    await router.isReady();
    return router.currentRoute.value;
  }

  it('navigates cleanly to /, /home, /download-page, /app, /app/, and /app?view=workspace without infinite redirect', async () => {
    const home = await navigate('/');
    expect(home.name).toBe('home');
    expect(home.path).toBe('/');

    const homeAlias = await navigate('/home');
    expect(homeAlias.name).toBe('home');
    expect(homeAlias.path).toBe('/home');

    const downloadAlias = await navigate('/download-page');
    expect(downloadAlias.name).toBe('home');
    expect(downloadAlias.path).toBe('/download-page');

    const app = await navigate('/app');
    expect(app.name).toBe('app');
    expect(app.path).toBe('/app');

    const appSlash = await navigate('/app/');
    expect(appSlash.name).toBe('app');
    expect(appSlash.path).toBe('/app/');

    const workspace = await navigate('/app?view=workspace');
    expect(workspace.name).toBe('app');
    expect(workspace.path).toBe('/app');
    expect(workspace.query.view).toBe('workspace');
  });

  it('navigates cleanly to /r/:token and redirects unknown paths to /app', async () => {
    const room = await navigate('/r/testroom123');
    expect(room.name).toBe('room');
    expect(room.params.token).toBe('testroom123');

    const fallback = await navigate('/unknown-path');
    expect(fallback.name).toBe('app');
    expect(fallback.path).toBe('/app');
  });
});
