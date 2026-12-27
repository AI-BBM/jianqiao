<script setup>
import { computed } from 'vue';
import {
  createEmptyChoiceSelection,
  hasActiveChoiceSelection,
  toggleChoiceNone,
  toggleChoiceOption
} from '../utils/choice.js';

const props = defineProps({
  choice: { type: Object, required: true },
  msgId: { type: [Number, String], default: 0 },
  blockIndex: { type: Number, default: 0 },
  /** Current draft selection when this card is actively being edited in composer */
  draftSelection: { type: Object, default: null },
  /** Previously submitted / restored answer for this card */
  answeredSelection: { type: Object, default: null },
  /** Whether the user clicked "重选" to unlock an already-answered card */
  reEditing: { type: Boolean, default: false },
  /** Global composer sending lock */
  sending: { type: Boolean, default: false },
  /** Guest read-only preview mode: intercept interactions to trigger login modal */
  guestMode: { type: Boolean, default: false }
});

const emit = defineEmits(['update-draft', 'start-reselect', 'cancel-reselect', 'require-login']);

const isMultiple = computed(() => props.choice?.mode === 'multiple');
const isAnswered = computed(() => hasActiveChoiceSelection(props.answeredSelection));
const isLocked = computed(() => isAnswered.value && !props.reEditing);

const displayedSelection = computed(() => {
  if (isLocked.value) {
    return props.answeredSelection || createEmptyChoiceSelection();
  }
  return props.draftSelection || createEmptyChoiceSelection();
});

const selectedIdSet = computed(() => new Set(displayedSelection.value?.selectedIds || []));
const isNoneSelected = computed(() => Boolean(displayedSelection.value?.selectedNone));

function handleOptionClick(optionId) {
  if (props.guestMode) {
    emit('require-login', 'choice');
    return;
  }
  if (isLocked.value || props.sending) return;
  const current = props.draftSelection || createEmptyChoiceSelection();
  const next = toggleChoiceOption(current, optionId, props.choice.mode);
  emit('update-draft', {
    msgId: props.msgId,
    blockIndex: props.blockIndex,
    choice: props.choice,
    selection: hasActiveChoiceSelection(next) ? next : null
  });
}

function handleNoneClick() {
  if (props.guestMode) {
    emit('require-login', 'choice');
    return;
  }
  if (isLocked.value || props.sending) return;
  const current = props.draftSelection || createEmptyChoiceSelection();
  const next = toggleChoiceNone(current, props.choice.mode);
  emit('update-draft', {
    msgId: props.msgId,
    blockIndex: props.blockIndex,
    choice: props.choice,
    selection: hasActiveChoiceSelection(next) ? next : null
  });
}

function handleReselectClick() {
  if (props.guestMode) {
    emit('require-login', 'choice');
    return;
  }
  emit('start-reselect');
}
</script>

<template>
  <section
    class="choice-card"
    :class="{
      'is-answered': isLocked,
      'is-editing': !isLocked && hasActiveChoiceSelection(draftSelection)
    }"
    :aria-label="choice.title"
  >
    <header class="choice-card-head">
      <div class="choice-card-title-row">
        <span class="choice-card-title">{{ choice.title }}</span>
        <span class="choice-mode-tag">{{ isMultiple ? '多选' : '单选' }}</span>
      </div>

      <div v-if="isLocked" class="choice-status-wrap">
        <span class="choice-answered-badge">✓ 已回复</span>
        <button
          type="button"
          class="choice-reselect-btn"
          :disabled="sending"
          @click="handleReselectClick"
        >
          重选
        </button>
      </div>

      <div v-else-if="isAnswered && reEditing" class="choice-status-wrap">
        <button
          type="button"
          class="choice-reselect-btn"
          :disabled="sending"
          @click="emit('cancel-reselect')"
        >
          取消
        </button>
      </div>
    </header>

    <div class="choice-options-list" :role="isMultiple ? 'group' : 'radiogroup'" :aria-label="choice.title">
      <button
        v-for="opt in choice.options"
        :key="opt.id"
        type="button"
        class="choice-option-item"
        :class="{
          selected: selectedIdSet.has(opt.id),
          locked: isLocked
        }"
        :role="isMultiple ? 'checkbox' : 'radio'"
        :aria-checked="String(selectedIdSet.has(opt.id))"
        :disabled="(!guestMode && isLocked) || sending"
        @click="handleOptionClick(opt.id)"
      >
        <span
          class="choice-indicator"
          :class="{
            radio: !isMultiple,
            checkbox: isMultiple,
            checked: selectedIdSet.has(opt.id)
          }"
          aria-hidden="true"
        >
          <svg
            v-if="isMultiple && selectedIdSet.has(opt.id)"
            viewBox="0 0 16 16"
            width="11"
            height="11"
            fill="none"
            stroke="currentColor"
            stroke-width="2.4"
            stroke-linecap="round"
            stroke-linejoin="round"
          >
            <polyline points="3.2 8.4 6.5 11.6 12.8 4.6" />
          </svg>
          <span v-else-if="!isMultiple && selectedIdSet.has(opt.id)" class="choice-radio-dot" />
        </span>

        <span class="choice-option-id">{{ opt.id }}</span>

        <span class="choice-option-text">
          <span class="choice-option-label">{{ opt.label }}</span>
          <span v-if="opt.desc" class="choice-option-desc">{{ opt.desc }}</span>
        </span>
      </button>

      <button
        v-if="choice.allowNone"
        type="button"
        class="choice-option-item choice-option-none"
        :class="{
          selected: isNoneSelected,
          locked: isLocked
        }"
        :role="isMultiple ? 'checkbox' : 'radio'"
        :aria-checked="String(isNoneSelected)"
        :disabled="(!guestMode && isLocked) || sending"
        @click="handleNoneClick"
      >
        <span
          class="choice-indicator"
          :class="{
            radio: !isMultiple,
            checkbox: isMultiple,
            checked: isNoneSelected
          }"
          aria-hidden="true"
        >
          <svg
            v-if="isMultiple && isNoneSelected"
            viewBox="0 0 16 16"
            width="11"
            height="11"
            fill="none"
            stroke="currentColor"
            stroke-width="2.4"
            stroke-linecap="round"
            stroke-linejoin="round"
          >
            <polyline points="3.2 8.4 6.5 11.6 12.8 4.6" />
          </svg>
          <span v-else-if="!isMultiple && isNoneSelected" class="choice-radio-dot" />
        </span>

        <span class="choice-option-text">
          <span class="choice-option-label choice-none-label">{{ choice.noneLabel }}</span>
        </span>
      </button>
    </div>
  </section>
</template>

<style scoped>
.choice-card {
  width: 100%;
  min-width: min(260px, 68vw);
  max-width: 420px;
  margin: 8px 0;
  padding: 12px;
  border-radius: 10px;
  background: var(--surface-subtle);
  border: 1px solid var(--border);
  color: var(--text);
  transition: border-color 0.16s var(--ease-ui), background-color 0.16s var(--ease-ui);
}

.choice-card:first-child {
  margin-top: 2px;
}

.choice-card:last-child {
  margin-bottom: 2px;
}

.choice-card.is-editing {
  border-color: var(--accent);
}

.choice-card-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
}

.choice-card-title-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  min-width: 0;
  flex: 1;
}

.choice-card-title {
  font-size: 14.5px;
  font-weight: 600;
  line-height: 1.4;
  color: var(--text);
  word-break: break-word;
}

.choice-mode-tag {
  display: inline-flex;
  align-items: center;
  padding: 1px 6px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
  line-height: 1.5;
  background: var(--accent-soft);
  color: var(--accent);
  white-space: nowrap;
}

.choice-status-wrap {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.choice-answered-badge {
  display: inline-flex;
  align-items: center;
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 11.5px;
  font-weight: 600;
  line-height: 1.5;
  background: var(--accent-soft);
  color: var(--accent);
  white-space: nowrap;
}

.choice-reselect-btn {
  border: 1px solid var(--border-strong);
  background: var(--surface);
  color: var(--text-secondary);
  border-radius: 6px;
  padding: 2px 8px;
  font-size: 11.5px;
  line-height: 1.4;
  cursor: pointer;
  white-space: nowrap;
  transition: background-color 0.14s ease, color 0.14s ease, border-color 0.14s ease;
}

.choice-reselect-btn:hover:not(:disabled) {
  background: var(--surface-hover);
  color: var(--text);
  border-color: var(--accent);
}

.choice-reselect-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.choice-options-list {
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.choice-option-item {
  display: flex;
  align-items: flex-start;
  gap: 9px;
  width: 100%;
  padding: 9px 10px;
  border-radius: 8px;
  border: 1px solid var(--border);
  background: var(--surface);
  color: var(--text);
  text-align: left;
  cursor: pointer;
  transition:
    border-color 0.15s var(--ease-ui),
    background-color 0.15s var(--ease-ui),
    box-shadow 0.15s var(--ease-ui);
}

.choice-option-item:hover:not(:disabled) {
  background: var(--surface-hover);
  border-color: var(--border-strong);
}

.choice-option-item.selected {
  border-color: var(--accent);
  background: var(--accent-soft);
}

.choice-option-item.locked {
  cursor: default;
}

.choice-option-item.locked:not(.selected) {
  opacity: 0.6;
}

.choice-option-none {
  border-style: dashed;
}

.choice-option-none.selected {
  border-style: solid;
}

.choice-indicator {
  flex-shrink: 0;
  width: 17px;
  height: 17px;
  margin-top: 2px;
  border: 1.6px solid var(--border-strong);
  background: var(--surface);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #ffffff;
  transition: border-color 0.14s ease, background-color 0.14s ease;
}

.choice-indicator.radio {
  border-radius: 50%;
}

.choice-indicator.checkbox {
  border-radius: 4px;
}

.choice-indicator.radio.checked {
  border-color: var(--accent);
}

.choice-radio-dot {
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: var(--accent);
}

.choice-indicator.checkbox.checked {
  border-color: var(--accent);
  background: var(--accent);
}

.choice-option-id {
  flex-shrink: 0;
  min-width: 20px;
  height: 20px;
  padding: 0 5px;
  margin-top: 0.5px;
  border-radius: 5px;
  background: var(--surface-subtle);
  border: 1px solid var(--border);
  color: var(--text-secondary);
  font-size: 11.5px;
  font-weight: 700;
  line-height: 18px;
  text-align: center;
}

.choice-option-item.selected .choice-option-id {
  background: var(--accent);
  border-color: var(--accent);
  color: #ffffff;
}

.choice-option-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  flex: 1;
}

.choice-option-label {
  font-size: 14px;
  font-weight: 500;
  line-height: 1.42;
  color: var(--text);
  word-break: break-word;
}

.choice-none-label {
  color: var(--text-secondary);
}

.choice-option-item.selected .choice-none-label {
  color: var(--text);
  font-weight: 600;
}

.choice-option-desc {
  font-size: 12.5px;
  line-height: 1.42;
  color: var(--text-muted);
  word-break: break-word;
}
</style>
