import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import { normalizeRoomMembersPayload } from '../src/utils/members.js';
import {
  applyReadReceiptToAssistant,
  applyReadReceiptToMembers,
  applyReadReceiptToRoomMembersData,
  computeMessageReadSummary,
  formatReadReceiptTime,
  isCustomerMember,
  isOfficialOrAiMessage,
  mergeAssistantReadCursor,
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
    expect(shellSrc).toContain('applyReadReceiptToRoomMembersData');
    expect(shellSrc).toContain('mergeAssistantReadCursor');
    expect(shellSrc).toContain('activeRoomAssistant');

    const modalSrc = fs.readFileSync(path.join(webSrc, 'components', 'ReadReceiptModal.vue'), 'utf8');
    expect(modalSrc).toContain('assistant');
  });
});

describe('Admin-only Assistant Read Receipts — Plan C (Issue #224)', () => {
  const sampleAssistant = {
    memberId: 'ai:assistant',
    name: '项目助手',
    role: 'ai',
    online: true,
    lastReadMsgId: 5170,
    readAt: '2026-12-09T07:12:30Z'
  };

  const customerRoomMembers = [
    { memberId: 'staff:小旭', name: '小旭', role: 'staff', online: true, lastReadMsgId: 5200, readAt: '' },
    { memberId: 'u_1', name: '王总', role: 'customer', online: true, lastReadMsgId: 5180, readAt: '2026-12-09T07:13:00Z' },
    { memberId: 'u_2', name: '李经理', role: 'customer', online: false, lastReadMsgId: 5160, readAt: '2026-12-09T07:10:00Z' }
  ];

  const internalRoomMembers = [
    { memberId: 'staff:小旭', name: '小旭', role: 'staff', online: true, lastReadMsgId: 5200, readAt: '' }
  ];

  it('parses top-level assistant last_read_msg_id and read_at without altering human totalCount', () => {
    const adminPayload = normalizeRoomMembersPayload({
      ok: true,
      room_token: 'tok_r1',
      total_count: 2,
      online_count: 1,
      members: [
        { member_id: 'staff:小旭', name: '小旭', role: 'staff', online: true },
        { member_id: 'u_1', name: '王总', role: 'customer', online: false, last_read_msg_id: 5150 }
      ],
      assistant: {
        member_id: 'ai:assistant',
        name: '项目助手',
        role: 'ai',
        online: true,
        last_read_msg_id: 5170,
        read_at: '2026-12-09T07:12:30Z'
      }
    });

    expect(adminPayload.totalCount).toBe(2);
    expect(adminPayload.members).toHaveLength(2);
    expect(adminPayload.assistant).toEqual({
      memberId: 'ai:assistant',
      name: '项目助手',
      role: 'ai',
      online: true,
      lastReadMsgId: 5170,
      readAt: '2026-12-09T07:12:30Z'
    });

    // Customer payload omits assistant read fields -> defaults cleanly to 0 / ''
    const customerPayload = normalizeRoomMembersPayload({
      ok: true,
      room_token: 'tok_r1',
      members: [],
      assistant: { member_id: 'ai:assistant', name: '项目助手', role: 'ai', online: true }
    });
    expect(customerPayload.assistant?.lastReadMsgId).toBe(0);
    expect(customerPayload.assistant?.readAt).toBe('');
  });

  it('applies Plan C rules across customer, internal-room admin, customer-room admin, and AI messages with strict admin-only gate', () => {
    const custReadMsg = { id: 5170, sender_role: 'customer', content: '请帮我查一下' };
    const custUnreadMsg = { id: 5171, sender_role: 'customer', content: '新问题' };
    const staffReadMsg = { id: 5165, sender_role: 'staff', content: '内部同步' };
    const staffUnreadMsg = { id: 5175, sender_role: 'admin', content: '最新指令' };
    const aiMsg = { id: 5168, sender_role: 'ai', content: '已收到' };
    const sysMsg = { id: 5169, sender_role: 'system', msg_type: 'system', content: '系统通知' };

    // Non-admin customer MUST NEVER see any read status (including assistant read)
    expect(
      shouldShowMessageReadStatus({ isAdmin: false, message: custReadMsg, members: customerRoomMembers, assistant: sampleAssistant })
    ).toBe(false);
    expect(
      shouldShowMessageReadStatus({ isAdmin: false, message: staffReadMsg, members: internalRoomMembers, assistant: sampleAssistant })
    ).toBe(false);

    // 1. Customer message -> 助手已读 / 助手未读
    expect(
      shouldShowMessageReadStatus({ isAdmin: true, message: custReadMsg, members: customerRoomMembers, assistant: sampleAssistant })
    ).toBe(true);
    const custReadSummary = computeMessageReadSummary(custReadMsg, customerRoomMembers, sampleAssistant);
    expect(custReadSummary).toMatchObject({
      mode: 'assistant',
      total: 1,
      readCount: 1,
      unreadCount: 0,
      status: 'all',
      label: '助手已读'
    });
    expect(custReadSummary.assistantStatus).toMatchObject({ isRead: true, readAt: '2026-12-09T07:12:30Z' });

    const custUnreadSummary = computeMessageReadSummary(custUnreadMsg, customerRoomMembers, sampleAssistant);
    expect(custUnreadSummary).toMatchObject({
      mode: 'assistant',
      total: 1,
      readCount: 0,
      unreadCount: 1,
      status: 'unread',
      label: '助手未读'
    });
    expect(custUnreadSummary.assistantStatus).toMatchObject({ isRead: false });

    // 2. Internal-only room (no customers) -> admin/staff message shows 助手已读 / 助手未读; AI message stays hidden
    expect(
      shouldShowMessageReadStatus({ isAdmin: true, message: staffReadMsg, members: internalRoomMembers, assistant: sampleAssistant })
    ).toBe(true);
    expect(
      shouldShowMessageReadStatus({ isAdmin: true, message: aiMsg, members: internalRoomMembers, assistant: sampleAssistant })
    ).toBe(false);
    expect(
      shouldShowMessageReadStatus({ isAdmin: true, message: sysMsg, members: internalRoomMembers, assistant: sampleAssistant })
    ).toBe(false);

    expect(computeMessageReadSummary(staffReadMsg, internalRoomMembers, sampleAssistant)).toMatchObject({
      mode: 'assistant',
      status: 'all',
      label: '助手已读'
    });
    expect(computeMessageReadSummary(staffUnreadMsg, internalRoomMembers, sampleAssistant)).toMatchObject({
      mode: 'assistant',
      status: 'unread',
      label: '助手未读'
    });

    // 3. Customer room + admin/staff message -> primary badge keeps customer progress AND attaches assistantStatus for modal
    const staffInCustRoom = computeMessageReadSummary(staffUnreadMsg, customerRoomMembers, sampleAssistant);
    expect(staffInCustRoom).toMatchObject({
      mode: 'customers',
      total: 2,
      readCount: 1,
      unreadCount: 1,
      status: 'partial',
      label: '1/2人已读'
    });
    expect(staffInCustRoom.assistantStatus).toMatchObject({ isRead: false, readAt: '2026-12-09T07:12:30Z' });

    // 4. Customer room + AI message -> customer progress only (no self-read assistantStatus)
    const aiInCustRoom = computeMessageReadSummary(aiMsg, customerRoomMembers, sampleAssistant);
    expect(aiInCustRoom).toMatchObject({
      mode: 'customers',
      total: 2,
      readCount: 1,
      unreadCount: 1,
      status: 'partial',
      label: '1/2人已读',
      assistantStatus: null
    });
  });

  it('updates assistant cursor monotonically on role="ai" SSE and prevents stale /members snapshot rollback', () => {
    const advanced = applyReadReceiptToAssistant(sampleAssistant, {
      room_token: 'tok_r1',
      member_id: 'ai:assistant',
      role: 'ai',
      name: '项目助手',
      last_read_msg_id: 5190,
      read_at: '2026-12-09T07:15:00Z'
    });
    expect(advanced.matched).toBe(true);
    expect(advanced.changed).toBe(true);
    expect(advanced.assistant?.lastReadMsgId).toBe(5190);
    expect(advanced.assistant?.readAt).toBe('2026-12-09T07:15:00Z');

    // Out-of-order older AI receipt MUST NOT regress
    const stale = applyReadReceiptToAssistant(advanced.assistant, {
      room_token: 'tok_r1',
      member_id: 'ai:assistant',
      role: 'ai',
      name: '项目助手',
      last_read_msg_id: 5100,
      read_at: '2026-12-09T07:00:00Z'
    });
    expect(stale.matched).toBe(true);
    expect(stale.changed).toBe(false);
    expect(stale.assistant?.lastReadMsgId).toBe(5190);
    expect(stale.assistant?.readAt).toBe('2026-12-09T07:15:00Z');

    // Stale HTTP /members snapshot MUST NOT roll back newer SSE assistant cursor
    const mergedAssistant = mergeAssistantReadCursor(advanced.assistant, {
      memberId: 'ai:assistant',
      name: '项目助手',
      role: 'ai',
      online: true,
      lastReadMsgId: 5170,
      readAt: '2026-12-09T07:12:30Z'
    });
    expect(mergedAssistant?.lastReadMsgId).toBe(5190);
    expect(mergedAssistant?.readAt).toBe('2026-12-09T07:15:00Z');

    // applyReadReceiptToRoomMembersData routes role="ai" strictly to top-level assistant without touching members[] or totalCount
    const roomData = {
      ok: true,
      roomToken: 'tok_r1',
      totalCount: 1,
      onlineCount: 1,
      offlineCount: 0,
      members: internalRoomMembers,
      assistant: sampleAssistant
    };
    const routed = applyReadReceiptToRoomMembersData(roomData, {
      room_token: 'tok_r1',
      member_id: 'ai:assistant',
      role: 'ai',
      name: '项目助手',
      last_read_msg_id: 5201,
      read_at: '2026-12-09T07:18:00Z'
    });
    expect(routed.changed).toBe(true);
    expect(routed.matched).toBe(true);
    expect(routed.data.totalCount).toBe(1);
    expect(routed.data.members).toHaveLength(1);
    expect(routed.data.assistant?.lastReadMsgId).toBe(5201);
  });
});
