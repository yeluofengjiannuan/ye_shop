<template>
  <div>
    <!-- 图标库：全局只挂一次 -->
    <svg width="0" height="0" style="position:absolute" aria-hidden="true">
      <defs>
        <symbol id="i-pin" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">
          <path d="M12 21s6.5-6.1 6.5-10.5a6.5 6.5 0 1 0-13 0C5.5 14.9 12 21 12 21z"/><circle cx="12" cy="10.3" r="2.3"/>
        </symbol>
        <symbol id="i-search" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round">
          <circle cx="11" cy="11" r="6.4"/><path d="M16 16.2 20.4 20.6"/>
        </symbol>
        <symbol id="i-cart" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">
          <path d="M3.2 4.4h2.3l2.2 9.7a1.7 1.7 0 0 0 1.7 1.3h7.5a1.7 1.7 0 0 0 1.6-1.3l1.2-6.2H6.3"/>
          <circle cx="9.6" cy="19.2" r="1.35"/><circle cx="17.1" cy="19.2" r="1.35"/>
        </symbol>
        <symbol id="i-menu" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">
          <path d="M4 7h16M4 12h16M4 17h11"/>
        </symbol>
        <symbol id="i-arrow" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">
          <path d="M4.8 12h13.6"/><path d="M13 6.6 18.6 12 13 17.4"/>
        </symbol>
        <symbol id="i-arrow-sm" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
          <path d="M8 5l7 7-7 7"/>
        </symbol>
        <symbol id="i-truck" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round">
          <path d="M2.8 7.2h9.4v8.3H2.8z"/><path d="M12.2 10.4h3.6l3.4 3v2.1h-7z"/>
          <circle cx="6.4" cy="17.6" r="1.6"/><circle cx="16.6" cy="17.6" r="1.6"/>
        </symbol>
        <symbol id="i-shield" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round">
          <path d="M12 3.4 19 5.7v6.4c0 4-2.8 6.7-7 8.1-4.2-1.4-7-4.1-7-8.1V5.7z"/><path d="m9 11.9 2.2 2.2 4-4.1"/>
        </symbol>
        <symbol id="i-box" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round">
          <path d="m12 3.4 7.6 4.2v8.7L12 20.6 4.4 16.3V7.6z"/><path d="M4.4 7.6 12 11.9l7.6-4.3"/><path d="M12 11.9v8.7"/>
        </symbol>
        <symbol id="i-return" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round">
          <path d="M4.4 9.6h9.8a4.6 4.6 0 0 1 0 9.2H7.4"/><path d="m8 5.6-4 4 4 4"/>
        </symbol>
        <symbol id="i-crown" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round">
          <path d="M3.6 8.4 7 13l5-6.4 5 6.4 3.4-4.6-1.6 9.2H5.2z"/>
        </symbol>

        <symbol id="c-tea" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.55" stroke-linecap="round" stroke-linejoin="round">
          <path d="M5.8 9.6h9.6v4.8a4.8 4.8 0 0 1-4.8 4.8h-.1a4.8 4.8 0 0 1-4.7-4.8z"/>
          <path d="M15.4 10.7h1.7a2.2 2.2 0 0 1 0 4.4h-1.7"/>
          <path d="M9 3.6c0 1-1.2 1.3-1.2 2.5M12.6 3.6c0 1-1.2 1.3-1.2 2.5"/>
        </symbol>
        <symbol id="c-scent" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.55" stroke-linecap="round" stroke-linejoin="round">
          <path d="M9.5 12.4h5v5a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2z"/>
          <path d="M11 12.4 8.8 5"/><path d="M12.4 12.4V4.2"/><path d="M13.8 12.4 16 5.4"/>
        </symbol>
        <symbol id="c-lamp" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.55" stroke-linecap="round" stroke-linejoin="round">
          <path d="M4 12.2V8.4A1.6 1.6 0 0 1 5.6 6.8h12.8A1.6 1.6 0 0 1 20 8.4v3.8"/>
          <path d="M2.8 13.4a1.7 1.7 0 0 1 3.4 0v3.2h11.6v-3.2a1.7 1.7 0 0 1 3.4 0v4.2a2 2 0 0 1-2 2H4.8a2 2 0 0 1-2-2z"/>
        </symbol>
        <symbol id="c-leaf" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.55" stroke-linecap="round" stroke-linejoin="round">
          <path d="M20.2 3.8c0 9.1-4.7 13.2-11.2 13.2H4.9c0-7.1 4.3-11.2 11.2-11.2"/>
          <path d="M5.4 18.9c2.6-4.6 6.1-7.7 10.7-9.8"/>
        </symbol>
        <symbol id="c-coffee" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.55" stroke-linecap="round" stroke-linejoin="round">
          <path d="M5.4 8.4h11v6.1a4.5 4.5 0 0 1-4.5 4.5h-2a4.5 4.5 0 0 1-4.5-4.5z"/>
          <path d="M16.4 9.9h1.5a2 2 0 0 1 0 4h-1.5"/><path d="M3.4 21.2h15.2"/>
        </symbol>
        <symbol id="c-pen" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.55" stroke-linecap="round" stroke-linejoin="round">
          <path d="m4.8 19.2 1.2-4.3L15.7 5.1a2 2 0 0 1 2.8 0l.3.3a2 2 0 0 1 0 2.8L8.9 17.9z"/>
          <path d="m14.5 6.3 3.2 3.2"/><path d="M4.8 19.2 8.9 18"/>
        </symbol>
        <symbol id="c-tent" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.55" stroke-linecap="round" stroke-linejoin="round">
          <path d="M12 3.6 3.4 20.2h17.2z"/><path d="m12 11.4 3.5 8.8"/><path d="m12 11.4-3.5 8.8"/>
        </symbol>
        <symbol id="c-shirt" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.55" stroke-linecap="round" stroke-linejoin="round">
          <path d="M8.6 3.8 4.9 6.1l1.7 4.2 1.9-.7v10.1h7V9.6l1.9.7L19 6.1l-3.6-2.3a3.4 3.4 0 0 1-6.8 0z"/>
        </symbol>
        <symbol id="c-snack" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.55" stroke-linecap="round" stroke-linejoin="round">
          <circle cx="12" cy="12" r="7.6"/>
          <path d="M9.4 9.8h.01M14.6 10.3h.01M10.6 14.6h.01M14.2 15h.01M17.4 7.4h.01"/>
        </symbol>
        <symbol id="c-more" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">
          <path d="M6 6h.01M12 6h.01M18 6h.01M6 12h.01M12 12h.01M18 12h.01M6 18h.01M12 18h.01M18 18h.01"/>
        </symbol>
        <symbol id="c-device" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.55" stroke-linecap="round" stroke-linejoin="round">
          <rect x="7" y="3.5" width="10" height="17" rx="2"/><path d="M10.6 17.4h2.8"/>
        </symbol>
        <symbol id="c-book" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.55" stroke-linecap="round" stroke-linejoin="round">
          <path d="M4.2 5.2c2.6-.8 5.2-.8 7.8.4 2.6-1.2 5.2-1.2 7.8-.4v12.4c-2.6-.8-5.2-.8-7.8.4-2.6-1.2-5.2-1.2-7.8-.4z"/><path d="M12 5.6v12.4"/>
        </symbol>
        <symbol id="c-baby" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.55" stroke-linecap="round" stroke-linejoin="round">
          <path d="M10 7.5h4l.9 2v9.2a1.5 1.5 0 0 1-1.5 1.5h-2.8a1.5 1.5 0 0 1-1.5-1.5V9.5z"/><path d="M10.8 4.2h2.4v2.1h-2.4z"/><path d="M10 11.5h4M10 14.5h4"/>
        </symbol>
        <symbol id="i-msg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round">
          <path d="M4 5.5h16v10H9.4L5.2 19v-3.5H4z"/><path d="M8 9.5h8M8 12.5h5"/>
        </symbol>
      </defs>
    </svg>

    <router-view />
  </div>
</template>

<script setup>
// 路由在 src/router.js 里配置：/ 首页，/product/:id 商品详情
</script>
