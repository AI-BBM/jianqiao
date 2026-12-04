import { describe, expect, it } from 'vitest';
import {
  classifySmsSendError,
  extractRoomTokenFromInput,
  isSingleRoomImmersion,
  isValidChinaMobile,
  LANDING_OPEN_ROOM_LIST,
  LANDING_OPEN_SINGLE_ROOM,
  LANDING_PROMPT_NICKNAME,
  normalizePhoneInput,
  resolvePostLoginLanding,
  shouldShowDesktopSidebar,
  SMS_ERROR_INVALID_INVITE,
  SMS_ERROR_NEED_INVITE,
  SMS_ERROR_NORMAL,
  validateNicknameInput
} from '../src/utils/onboarding.js';

describe('Login & Onboarding Policy', () => {
  it('validates and normalizes China mainland mobile numbers', () => {
    expect(normalizePhoneInput('+86 138-0013-8000')).toBe('13800138000');
    expect(isValidChinaMobile('13800138000')).toBe(true);
    expect(isValidChinaMobile('12800138000')).toBe(false);
    expect(isValidChinaMobile('1380013800')).toBe(false);
  });

  it('classifies SMS send 403 invite errors accurately', () => {
    expect(classifySmsSendError(403, 'SMS_ACCESS_DENIED', 'missing_invite')).toBe(SMS_ERROR_NEED_INVITE);
    expect(classifySmsSendError(403, 'SMS_ACCESS_DENIED', '')).toBe(SMS_ERROR_NEED_INVITE);
    expect(classifySmsSendError(403, 'SMS_ACCESS_DENIED', 'invalid_invite')).toBe(SMS_ERROR_INVALID_INVITE);
    expect(classifySmsSendError(429, 'SMS_COOLDOWN', '')).toBe(SMS_ERROR_NORMAL);
  });

  it('extracts room tokens from full URLs, pasted share text, and raw tokens', () => {
    expect(extractRoomTokenFromInput('https://chat.aibbm.cn/r/abc123_XYZ')).toBe('abc123_XYZ');
    expect(extractRoomTokenFromInput('请打开 https://chat.aibbm.cn/r/room-88?a=1#top')).toBe('room-88');
    expect(extractRoomTokenFromInput('tok_12345678')).toBe('tok_12345678');
    expect(extractRoomTokenFromInput('https://chat.aibbm.cn/app')).toBe('');
    expect(extractRoomTokenFromInput('abc')).toBe('');
  });

  it('validates nickname length and rejects embedded 11-digit mobile numbers', () => {
    expect(validateNicknameInput('').valid).toBe(false);
    expect(validateNicknameInput('   ').valid).toBe(false);
    expect(validateNicknameInput('a'.repeat(33)).valid).toBe(false);
    expect(validateNicknameInput('13800138000').valid).toBe(false);
    expect(validateNicknameInput('张总15912345678').valid).toBe(false);

    const ok = validateNicknameInput('  王总  ');
    expect(ok.valid).toBe(true);
    expect(ok.normalized).toBe('王总');
  });

  it('resolves post-login landing and desktop sidebar visibility for single vs multi-project users', () => {
    const r1 = { token: 't1', name: '项目A', archived: false };
    const r2 = { token: 't2', name: '项目B', archived: false };
    const arch = { token: 't3', name: '已归档', archived: true };

    // Need nickname first
    expect(resolvePostLoginLanding({ isAdmin: false, needNickname: true, rooms: [r1] }).action).toBe(
      LANDING_PROMPT_NICKNAME
    );

    // Single active room regular user -> direct open + desktop sidebar hidden!
    const single = resolvePostLoginLanding({ isAdmin: false, needNickname: false, rooms: [r1, arch] });
    expect(single.action).toBe(LANDING_OPEN_SINGLE_ROOM);
    expect(single.singleRoom.token).toBe('t1');
    expect(shouldShowDesktopSidebar({ isAdmin: false, rooms: [r1, arch], viewportWidth: 1200 })).toBe(false);
    expect(isSingleRoomImmersion({ isAdmin: false, rooms: [r1, arch] })).toBe(true);

    // Multi-room regular user -> room list + desktop sidebar visible
    expect(resolvePostLoginLanding({ isAdmin: false, needNickname: false, rooms: [r1, r2] }).action).toBe(
      LANDING_OPEN_ROOM_LIST
    );
    expect(shouldShowDesktopSidebar({ isAdmin: false, rooms: [r1, r2], viewportWidth: 1200 })).toBe(true);
    expect(shouldShowDesktopSidebar({ isAdmin: false, rooms: [r1, r2], viewportWidth: 420 })).toBe(false);

    // Admin with 1 room -> still shows sidebar & room list, never nickname prompt
    expect(resolvePostLoginLanding({ isAdmin: true, needNickname: true, rooms: [r1] }).action).toBe(
      LANDING_OPEN_ROOM_LIST
    );
    expect(shouldShowDesktopSidebar({ isAdmin: true, rooms: [r1], viewportWidth: 1200 })).toBe(true);
  });
});
