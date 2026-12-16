<template>
  <aside class="catpanel">
    <div
      v-for="item in rows"
      :key="item.id"
      class="row"
      @click="$emit('select', item)"
    >
      <svg class="ic"><use :href="'#' + iconOf(item.name)" /></svg>
      <span class="nm">{{ item.name }}</span>
      <svg class="chv"><use href="#i-arrow-sm" /></svg>
    </div>

    <div class="row" @click="$emit('select', null)">
      <svg class="ic"><use href="#c-more" /></svg>
      <span class="nm">全部分类</span>
      <svg class="chv"><use href="#i-arrow-sm" /></svg>
    </div>
  </aside>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  /** 一级分类数组（来自 /api/category/tree） */
  categories: { type: Array, default: () => [] }
})
defineEmits(['select'])

/**
 * 后端的分类 iconUrl 目前是统一的占位地址，这里按分类名匹配本地 SVG 图标；
 * 不认识的名字统一落到「更多」，不再按数组下标硬套，避免图标和品类对不上。
 */
const ICON_RULES = [
  { keys: ['数码', '手机', '电脑', '电子', '相机', '耳机', '家电', '电器'], icon: 'c-device' },
  { keys: ['家居', '家具', '家装', '厨具', '厨卫'], icon: 'c-lamp' },
  { keys: ['服饰', '服装', '女装', '男装', '鞋', '包', '衬衣'], icon: 'c-shirt' },
  { keys: ['食品', '零食', '饮料', '生鲜', '茶'], icon: 'c-snack' },
  { keys: ['美妆', '护肤', '香氛', '洗护'], icon: 'c-scent' },
  { keys: ['运动', '户外', '旅行'], icon: 'c-tent' },
  { keys: ['母婴', '童装', '玩具'], icon: 'c-baby' },
  { keys: ['图书', '文具', '教育'], icon: 'c-book' },
  { keys: ['清洁', '日用'], icon: 'c-leaf' }
]

const iconOf = (name = '') => {
  const hit = ICON_RULES.find((rule) => rule.keys.some((key) => String(name).includes(key)))
  return hit?.icon || 'c-more'
}

/** 面板高度固定 366，留一行给「全部分类」，所以最多 9 行 */
const rows = computed(() => (props.categories || []).slice(0, 9))
</script>
