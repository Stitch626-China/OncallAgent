<script setup lang="ts">
import { ArrowRight, Eye, EyeOff, Layers3, LoaderCircle } from "lucide-vue-next";
import { computed, reactive, ref } from "vue";
import { useRoute, useRouter } from "vue-router";

import { APP_TITLE } from "../config";
import { useAuthStore } from "../stores/auth";

const props = defineProps<{ readonly mode: "login" | "register" }>();
const auth = useAuthStore();
const route = useRoute();
const router = useRouter();
const form = reactive({ displayName: "", email: "", password: "" });
const passwordVisible = ref(false);
const isLogin = computed(() => props.mode === "login");
const heading = computed(() => (isLogin.value ? "欢迎回来" : "创建工作台"));
const submitLabel = computed(() => (isLogin.value ? "登录" : "注册并进入"));
const alternatePath = computed(() => (isLogin.value ? "/register" : "/login"));
const alternateLabel = computed(() => (isLogin.value ? "还没有账号？创建工作台" : "已有账号？直接登录"));

function intendedPath(): string {
  const redirect = route.query.redirect;
  return typeof redirect === "string" && redirect.startsWith("/") ? redirect : "/chat";
}

async function submit(): Promise<void> {
  try {
    if (isLogin.value) {
      await auth.login({ email: form.email, password: form.password });
    } else {
      await auth.register({
        displayName: form.displayName,
        email: form.email,
        password: form.password
      });
    }
    await router.replace(intendedPath());
  } catch {
    // The auth store publishes the normalized API error to global feedback.
  }
}
</script>

<template>
  <main class="auth-view">
    <aside class="auth-view__story" aria-label="工作台介绍">
      <div class="auth-view__story-brand"><span class="auth-view__mark"><Layers3 :size="19" stroke-width="1.7" aria-hidden="true" /></span><span>{{ APP_TITLE }}</span></div>
      <div class="auth-view__story-content">
        <h2>把对话、知识与诊断，放进同一个工作台。</h2>
        <p>让回答有依据，让诊断可追溯。</p>
      </div>
      <div class="auth-view__visual" aria-hidden="true"><span class="auth-view__visual-node" /><i /><i /><i /><b /></div>
    </aside>
    <section class="auth-view__panel" :aria-labelledby="`${mode}-title`">
      <RouterLink class="auth-view__brand" to="/login">
        <span class="auth-view__mark auth-view__mark--paper"><Layers3 :size="18" stroke-width="1.7" aria-hidden="true" /></span>
        <span>{{ APP_TITLE }}</span>
      </RouterLink>
      <div class="auth-view__intro">
        <h1 :id="`${mode}-title`">{{ heading }}</h1>
        <p>{{ isLogin ? "继续你的对话、知识与诊断工作。" : "用一个账号管理你的对话、知识与诊断记录。" }}</p>
      </div>
      <form class="auth-view__form" @submit.prevent="submit">
        <label v-if="!isLogin">
          <span>昵称</span>
          <input v-model.trim="form.displayName" autocomplete="name" required />
        </label>
        <label>
          <span>邮箱</span>
          <input v-model.trim="form.email" autocomplete="email" inputmode="email" type="email" required />
        </label>
        <label>
          <span>密码</span>
          <span class="auth-view__password"><input v-model="form.password" :autocomplete="isLogin ? 'current-password' : 'new-password'" minlength="8" :type="passwordVisible ? 'text' : 'password'" required /><button type="button" :aria-label="passwordVisible ? '隐藏密码' : '显示密码'" :title="passwordVisible ? '隐藏密码' : '显示密码'" @click="passwordVisible = !passwordVisible"><EyeOff v-if="passwordVisible" :size="17" aria-hidden="true" /><Eye v-else :size="17" aria-hidden="true" /></button></span>
        </label>
        <button class="auth-view__submit" type="submit" :disabled="auth.isLoading">
          <span>{{ auth.isLoading ? (isLogin ? "正在登录" : "正在创建") : submitLabel }}</span>
          <LoaderCircle v-if="auth.isLoading" class="auth-view__spin" :size="17" aria-hidden="true" /><ArrowRight v-else :size="17" aria-hidden="true" />
        </button>
      </form>
      <RouterLink class="auth-view__alternate" :to="alternatePath">{{ alternateLabel }}</RouterLink>
    </section>
  </main>
</template>

<style scoped>
.auth-view { background: var(--surface-raised); display: grid; grid-template-columns: minmax(0, 1.12fr) minmax(0, 1fr); min-height: 100dvh; }
.auth-view__mark { align-items: center; background: var(--accent); border: 1px solid #337d68; border-radius: 4px; color: #f2f7ef; display: inline-flex; height: 2.1rem; justify-content: center; width: 2.1rem; }
.auth-view__mark--paper { background: var(--accent-soft); border-color: var(--accent-border); color: var(--accent-strong); height: 1.9rem; width: 1.9rem; }
.auth-view__panel { align-self: center; margin: 0 auto; max-width: 28rem; padding: clamp(2rem, 5vw, 3.5rem); width: 100%; }
.auth-view__brand { align-items: center; color: var(--text-primary); display: inline-flex; font-size: var(--text-body); font-weight: 600; gap: 0.55rem; text-decoration: none; }
.auth-view__intro { margin: 3rem 0 2rem; }
.auth-view__intro h1 { font-family: var(--font-serif); font-size: clamp(1.8rem, 4vw, 2.15rem); font-weight: 600; letter-spacing: -0.02em; line-height: 1.3; margin: 0; }
.auth-view__intro p { color: var(--text-secondary); font-size: var(--text-body); line-height: 1.7; margin: 0.7rem 0 0; }
.auth-view__form { display: grid; gap: 1rem; }
label { color: var(--text-secondary); display: grid; font-size: var(--text-small); font-weight: 600; gap: 0.4rem; }
input { background: var(--surface); border: 1px solid var(--line-strong); border-radius: var(--radius-sm); color: var(--text-primary); font-size: var(--text-body); min-height: 2.9rem; padding: 0 0.8rem; width: 100%; }
input:focus { border-color: var(--accent); outline: 3px solid var(--accent-focus); outline-offset: 1px; }
.auth-view__password { display: block; position: relative; }
.auth-view__password input { padding-right: 2.8rem; }
.auth-view__password button { align-items: center; border-radius: 4px; color: var(--text-tertiary); display: inline-flex; height: 2.3rem; justify-content: center; position: absolute; right: 0.28rem; top: 0.3rem; width: 2.3rem; }
.auth-view__password button:hover { background: var(--surface-hover); color: var(--text-primary); }
.auth-view__submit { align-items: center; background: var(--accent); border-radius: var(--radius-sm); color: #f5f9f2; display: flex; font-size: var(--text-body); font-weight: 600; justify-content: space-between; margin-top: 0.4rem; min-height: 2.95rem; padding: 0 0.95rem; }
.auth-view__submit:hover:not(:disabled) { background: var(--accent-strong); }
.auth-view__submit:disabled { cursor: wait; opacity: 0.72; }
.auth-view__spin { animation: auth-spin 0.8s linear infinite; }
.auth-view__alternate { color: var(--accent-strong); display: inline-block; font-size: var(--text-small); font-weight: 600; margin-top: 1.4rem; text-decoration: none; }
.auth-view__alternate:hover { text-decoration: underline; text-underline-offset: 3px; }
.auth-view__story { background: var(--rail); color: var(--rail-text); display: flex; flex-direction: column; justify-content: space-between; overflow: hidden; padding: clamp(2rem, 4.5vw, 4.5rem); position: relative; }
.auth-view__story-brand { align-items: center; display: flex; font-family: var(--font-serif); font-size: 1.1rem; font-weight: 600; gap: 0.65rem; }
.auth-view__story-content { margin: 4rem 0 2rem; max-width: 34rem; }
.auth-view__story-content h2 { font-family: var(--font-serif); font-size: clamp(2rem, 3.4vw, 3.5rem); font-weight: 500; letter-spacing: -0.02em; line-height: 1.4; margin: 0; }
.auth-view__story-content p { color: #b9c6bd; font-size: var(--text-body); line-height: 1.8; margin: 1.2rem 0 0; }
.auth-view__visual { aspect-ratio: 1.55; border: 1px solid rgb(147 198 173 / 22%); border-radius: 50%; margin: 1rem 0 -4rem; max-width: 34rem; position: relative; width: 100%; }
.auth-view__visual::before, .auth-view__visual::after { border: 1px solid rgb(147 198 173 / 14%); border-radius: 50%; content: ""; inset: 16%; position: absolute; }
.auth-view__visual::after { inset: 34%; }
.auth-view__visual i { background: rgb(147 198 173 / 12%); position: absolute; }
.auth-view__visual i:nth-of-type(1) { height: 1px; left: 8%; right: 8%; top: 50%; }
.auth-view__visual i:nth-of-type(2) { bottom: 8%; top: 8%; left: 50%; width: 1px; }
.auth-view__visual i:nth-of-type(3) { height: 0.32rem; width: 0.32rem; background: #b8543f; border-radius: 50%; left: 66%; top: 33%; }
.auth-view__visual-node { background: rgb(31 107 88 / 30%); border: 1px solid #3f8a72; display: block; height: 0.9rem; left: calc(50% - 0.45rem); position: absolute; top: calc(50% - 0.45rem); width: 0.9rem; }
.auth-view__visual b { border: 1px solid rgb(147 198 173 / 18%); border-radius: 50%; display: block; height: 32%; left: 34%; position: absolute; top: 34%; width: 32%; }
@media (max-width: 900px) { .auth-view__panel { padding: 2.25rem; }.auth-view__story { padding: 2.25rem; } }
@media (max-width: 650px) { .auth-view { grid-template-columns: minmax(0, 1fr); }.auth-view__story { display: none; }.auth-view__panel { padding: 2rem 1.5rem; } }
@keyframes auth-spin { to { transform: rotate(360deg); } }
</style>
