<template>
  <router-link class="card" :to="`/product/${product.id}`">
    <div class="thumb" :style="{ height: height + 'px' }">
      <span v-if="badge" class="badge" :class="{ soft: soft }">{{ badge }}</span>
      <img class="cover" :src="src" :alt="product.name" loading="lazy" @error="onError" />
    </div>
    <div class="cbody">
      <div class="ttl" :title="product.name">{{ product.name }}</div>
      <div class="sp" :title="product.sellPoint">{{ product.sellPoint || '—' }}</div>
      <div class="price">
        <span class="now"><i>¥</i>{{ priceText }}</span>
        <span v-if="product.salesCount" class="sold">已售 {{ sold }}</span>
      </div>
    </div>
  </router-link>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { USE_REMOTE_IMAGES, looksLikeUrl, coverFallback, COVER_PLACEHOLDER } from '../config'
import { money } from '../utils/format'

const props = defineProps({
  product: { type: Object, required: true },
  height: { type: Number, default: 238 },
  badge: { type: String, default: '' },
  soft: { type: Boolean, default: false }
})

const src = ref('')

const resolve = () => {
  const raw = props.product?.image
  // USE_REMOTE_IMAGES=false 时统一用本地占位图，避免测试图糊在页面上
  src.value = USE_REMOTE_IMAGES && looksLikeUrl(raw)
    ? raw
    : coverFallback(props.product?.categoryId)
}

watch(
  () => [props.product?.id, props.product?.image, props.product?.categoryId],
  resolve,
  { immediate: true }
)

/** 远程图挂了依次降级：同分类占位图 -> 通用兜底图 */
const onError = () => {
  const fb = coverFallback(props.product?.categoryId)
  src.value = src.value === fb ? COVER_PLACEHOLDER : fb
}

const priceText = computed(() => money(props.product?.price))

const sold = computed(() => {
  const n = Number(props.product?.salesCount || 0)
  return n >= 1000 ? `${(n / 1000).toFixed(1).replace(/\.0$/, '')}k` : String(n)
})
</script>
