<template>
  <div class="region-picker">
    <select :value="province" @change="onProvince">
      <option value="">省份</option>
      <option v-for="p in provinces" :key="p.value" :value="p.value">{{ p.label }}</option>
    </select>

    <select :value="city" :disabled="!province" @change="onCity">
      <option value="">城市</option>
      <option v-for="c in cities" :key="c.value" :value="c.value">{{ c.label }}</option>
    </select>

    <select :value="district" :disabled="!city" @change="onDistrict">
      <option value="">区 / 县</option>
      <option v-for="d in districts" :key="d.value" :value="d.value">{{ d.label }}</option>
    </select>
  </div>
</template>

<script setup>
/**
 * 省 / 市 / 区三级联动选择器
 * 数据来自 element-china-area-data 的 pcaTextArr（31 个省，三级树）
 * 用法：<RegionPicker v-model:province="form.province" v-model:city="form.city" v-model:district="form.district" />
 */
import { computed } from 'vue'
import { pcaTextArr } from 'element-china-area-data'

const props = defineProps({
  province: { type: String, default: '' },
  city: { type: String, default: '' },
  district: { type: String, default: '' }
})
const emit = defineEmits(['update:province', 'update:city', 'update:district'])

const provinces = pcaTextArr

const cities = computed(() => {
  const p = provinces.find((x) => x.value === props.province)
  return p?.children || []
})

const districts = computed(() => {
  const c = cities.value.find((x) => x.value === props.city)
  return c?.children || []
})

const onProvince = (e) => {
  emit('update:province', e.target.value)
  // 换省必须清空市/区，否则会带着上一级的旧值提交
  emit('update:city', '')
  emit('update:district', '')
}

const onCity = (e) => {
  emit('update:city', e.target.value)
  emit('update:district', '')
}

const onDistrict = (e) => emit('update:district', e.target.value)
</script>
