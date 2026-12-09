import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import { normalizeRoomMembersPayload } from '../src/utils/members.js';
import {
  applyReadReceiptToMembers,
  computeMessageReadSummary,
  formatReadReceiptTime,
  isCustomerMember,
  isOfficialOrAiMessage,
  mergeRoomMembersReadCursors,
  shouldShowMessageReadStatus
} from '../src/utils/readReceipts.js';

const thisDir = path.dirname(fileURLToPath(import.meta.url));
const webSrc = path.resolve(thisDir, '../src');

describe('Admin-only Message Read Receipts (Issue #201)', () => {
  const sampleMembers = [
    {
      memberId: 'staff:小旭',
      name: '小旭',
      role: 'staff',
      online: true,
      lastReadMsgId: 5000,
      readAt: '2026-12-09T03:55:00Z'
    },
    {
      memberId: 'u_1',
      name: '王总',
      role: 'customer',
      online: true,
      lastReadMsgId: 4900,
      readAt: '2026-12-09T03:54:00Z'
    },
    {
      memberId: 'u_2',
      name: '李经理',
      role: 'customer',
      online: false,
      lastReadMsgId: 4850,
      readAt: '2026-12-09T03:40:00Z'
    },
    {
      memberId: 'ai:assistant',
      name: '项目助手',
      role: 'ai',
      online: true,
      lastReadMsgId: 0,
      readAt: ''
    }
  ];

  it('parses last_read_msg_id and read_at in normalizeRoomMembersPayload with safe defaults', () => {
    const adminPayload = normalizeRoomMembersPayload({
      ok: true,
      room_token: 'tok_r1',
      members: [
        {
          member_id: 'u_1',
          name: '王总',
          role: 'customer',
          online: true,
          last_read_msg_id: 4883,
          read_at: '2026-12-09T03:54:00Z'
        },
        {
          member_id: 'u_2',
          name: '李经理',
          role: 'customer',
          online: false
        }
      ]
    });

    expect(adminPayload.members).toHaveLength(2);
    expect(adminPayload.members[0].lastReadMsgId).toBe(4883);
    expect(adminPayload.members[0].readAt).toBe('2026-12-09T03:54:00Z');
    expect(adminPayload.members[1].lastReadMsgId).toBe(0);
    expect(adminPayload.members[1].readAt).toBe('');
  });

  it('enforces strict admin-only visibility and filters system, temp, customer-sent, and no-customer rooms', () => {
    const staffMsg = { id: 4880, sender_role: 'staff', content: '方案已更新' };
    const aiMsg = { id: 4881, sender_role: 'ai', content: '已完成排查' };
    const adminMsg = { id: 4882, sender_role: 'admin', content: '请确认' };
    const customerMsg = { id: 4883, sender_role: 'customer', content: '好的' };
    const systemMsg = { id: 4884, sender_role: 'system', msg_type: 'system', content: '系统通知' };
    const tempMsg = { id: 0, sender_role: 'staff', content: '本地发送中' };

    expect(isCustomerMember({ role: 'customer' })).toBe(true);
    expect(isCustomerMember({ role: 'user' })).toBe(true);
    expect(isCustomerMember({ role: 'staff' })).toBe(false);
    expect(isCustomerMember({ role: 'admin' })).toBe(false);
    expect(isCustomerMember({ role: 'ai' })).toBe(false);

    expect(isOfficialOrAiMessage(staffMsg)).toBe(true);
    expect(isOfficialOrAiMessage(aiMsg)).toBe(true);
    expect(isOfficialOrAiMessage(adminMsg)).toBe(true);
    expect(isOfficialOrAiMessage(customerMsg)).toBe(false);
    expect(isOfficialOrAiMessage(systemMsg)).toBe(false);

    // Non-admin customer MUST NEVER see read status
    expect(shouldShowMessageReadStatus({ isAdmin: false, message: staffMsg, members: sampleMembers })).toBe(false);
    expect(shouldShowMessageReadStatus({ isAdmin: false, message: aiMsg, members: sampleMembers })).toBe(false);

    // Admin sees read status for delivered staff/admin/ai messages when customers exist
    expect(shouldShowMessageReadStatus({ isAdmin: true, message: staffMsg, members: sampleMembers })).toBe(true);
    expect(shouldShowMessageReadStatus({ isAdmin: true, message: aiMsg, members: sampleMembers })).toBe(true);
    expect(shouldShowMessageReadStatus({ isAdmin: true, message: adminMsg, members: sampleMembers })).toBe(true);

    // Filtered cases even for admin
    expect(shouldShowMessageReadStatus({ isAdmin: true, message: customerMsg, members: sampleMembers })).toBe(false);
    expect(shouldShowMessageReadStatus({ isAdmin: true, message: systemMsg, members: sampleMembers })).toBe(false);
    expect(shouldShowMessageReadStatus({ isAdmin: true, message: tempMsg, members: sampleMembers })).toBe(false);

    // Internal-only room without registered customers -> hidden (no ugly 0/0)
    const internalOnly = [sampleMembers[0], sampleMembers[3]];
    expect(shouldShowMessageReadStatus({ isAdmin: true, message: staffMsg, members: internalOnly })).toBe(false);
  });

  it('computes accurate single-customer and multi-customer read summaries and labels', () => {
    const singleCustomer = [sampleMembers[0], sampleMembers[1]]; // staff + 王总 (lastReadMsgId=4900)

    const singleRead = computeMessageReadSummary({ id: 4900, sender_role: 'staff' }, singleCustomer);
    expect(singleRead).toMatchObject({
      total: 1,
      readCount: 1,
      unreadCount: 0,
      status: 'all',
      label: '已读'
    });
    expect(singleRead.readMembers.map((m) => m.memberId)).toEqual(['u_1']);
    expect(singleRead.unreadMembers).toEqual([]);

    const singleUnread = computeMessageReadSummary({ id: 4901, sender_role: 'staff' }, singleCustomer);
    expect(singleUnread).toMatchObject({
      total: 1,
      readCount: 0,
      unreadCount: 1,
      status: 'unread',
      label: '未读'
    });

    // Multi-customer: 王总 (4900), 李经理 (4850)
    const multiAllRead = computeMessageReadSummary({ id: 4850, sender_role: 'staff' }, sampleMembers);
    expect(multiAllRead).toMatchObject({
      total: 2,
      readCount: 2,
      unreadCount: 0,
      status: 'all',
      label: '全部已读'
    });
    // Sorted by readAt descending: 王总 (03:54) before 李经理 (03:40)
    expect(multiAllRead.readMembers.map((m) => m.memberId)).toEqual(['u_1', 'u_2']);

    const multiPartial = computeMessageReadSummary({ id: 4880, sender_role: 'ai' }, sampleMembers);
    expect(multiPartial).toMatchObject({
      total: 2,
      readCount: 1,
      unreadCount: 1,
      status: 'partial',
      label: '1/2人已读'
    });
    expect(multiPartial.readMembers.map((m) => m.memberId)).toEqual(['u_1']);
    expect(multiPartial.unreadMembers.map((m) => m.memberId)).toEqual(['u_2']);

    const multiUnread = computeMessageReadSummary({ id: 4950, sender_role: 'staff' }, sampleMembers);
    expect(multiUnread).toMatchObject({
      total: 2,
      readCount: 0,
      unreadCount: 2,
      status: 'unread',
      label: '未读'
    });
  });

  it('applies SSE read_receipt monotonically without regressions and handles unseen customers', () => {
    // Advance 李经理 from 4850 -> 4920
    const advanced = applyReadReceiptToMembers(sampleMembers, {
      room_token: 'tok_r1',
      member_id: 'u_2',
      role: 'customer',
      name: '李经理',
      last_read_msg_id: 4920,
      read_at: '2026-12-09T04:01:00Z'
    });
    expect(advanced.matched).toBe(true);
    expect(advanced.changed).toBe(true);
    const updatedLi = advanced.members.find((m) => m.memberId === 'u_2');
    expect(updatedLi?.lastReadMsgId).toBe(4920);
    expect(updatedLi?.readAt).toBe('2026-12-09T04:01:00Z');

    // Out-of-order older receipt (4800 < 4920) MUST NOT regress lastReadMsgId or overwrite readAt
    const regressed = applyReadReceiptToMembers(advanced.members, {
      room_token: 'tok_r1',
      member_id: 'u_2',
      role: 'customer',
      name: '李经理',
      last_read_msg_id: 4800,
      read_at: '2026-12-09T03:00:00Z'
    });
    expect(regressed.matched).toBe(true);
    expect(regressed.changed).toBe(false);
    const stillLi = regressed.members.find((m) => m.memberId === 'u_2');
    expect(stillLi?.lastReadMsgId).toBe(4920);
    expect(stillLi?.readAt).toBe('2026-12-09T04:01:00Z');

    // New unseen customer arrives via SSE read_receipt -> appended cleanly and flagged matched=false
    const unseen = applyReadReceiptToMembers(advanced.members, {
      room_token: 'tok_r1',
      member_id: 'u_3',
      role: 'customer',
      name: '赵总监',
      last_read_msg_id: 4920,
      read_at: '2026-12-09T04:02:00Z'
    });
    expect(unseen.matched).toBe(false);
    expect(unseen.changed).toBe(true);
    expect(unseen.members.some((m) => m.memberId === 'u_3' && m.lastReadMsgId === 4920)).toBe(true);

    // Stale HTTP /members snapshot arriving after newer SSE read_receipt MUST NOT regress cursor
    const mergedAfterStaleFetch = mergeRoomMembersReadCursors(advanced.members, [
      {
        memberId: 'u_1',
        name: '王总',
        role: 'customer',
        online: true,
        lastReadMsgId: 4900,
        readAt: '2026-12-09T03:54:00Z'
      },
      {
        memberId: 'u_2',
        name: '李经理',
        role: 'customer',
        online: true,
        lastReadMsgId: 4850,
        readAt: '2026-12-09T03:40:00Z'
      }
    ]);
    const liMerged = mergedAfterStaleFetch.find((m) => m.memberId === 'u_2');
    expect(liMerged?.lastReadMsgId).toBe(4920);
    expect(liMerged?.readAt).toBe('2026-12-09T04:01:00Z');
    expect(liMerged?.online).toBe(true);
  });

  it('formats friendly read_at timestamps and wires SSE/UI components cleanly', () => {
    const now = new Date(2026, 11, 9, 12, 0, 0, 0).getTime();
    const todayIso = new Date(2026, 11, 9, 10, 5, 0, 0).toISOString();
    expect(formatReadReceiptTime(todayIso, now)).toBe('今天 10:05');
    expect(formatReadReceiptTime('', now)).toBe('');

    const sseSrc = fs.readFileSync(path.join(webSrc, 'api', 'sse.js'), 'utf8');
    expect(sseSrc).toContain('onReadReceipt');
    expect(sseSrc).toContain("es.addEventListener('read_receipt'");

    const workspaceSrc = fs.readFileSync(path.join(webSrc, 'components', 'ChatWorkspace.vue'), 'utf8');
    expect(workspaceSrc).toContain('msg-read-badge');
    expect(workspaceSrc).toContain('open-read-receipt');

    const shellSrc = fs.readFileSync(path.join(webSrc, 'components', 'ChatShellApp.vue'), 'utf8');
    expect(shellSrc).toContain('onReadReceipt');
    expect(shellSrc).toContain('ReadReceiptModal');
  });
});
