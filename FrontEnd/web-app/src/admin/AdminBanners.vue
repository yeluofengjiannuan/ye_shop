<template>
  <div>
    <div class="ad-card">
      <div class="ad-card-head">
        <h3>轮播图</h3>
        <div class="ad-tools">
          <button class="mini" @click="startAdd">{{ showForm && !editingId ? '收起' : '＋ 新增' }}</button>
        </div>
      </div>

      <!-- [BACKEND-TODO] 需要后端：后台轮播全量列表（含已停用）；停用后刷新会从当前列表中消失 -->
      <div v-if="showForm" class="ad-form">
        <div class="row2">
          <label>标题<input v-model.trim="form.title" placeholder="活动名" /></label>
          <label>排序<input v-model.number="form.sort" type="number" placeholder="0" /></label>
        </div>
        <label>图片地址<input v-model.trim="form.imageUrl" placeholder="https://… / 或 /ph/banner-01.svg" /></label>
        <label>跳转链接<input v-model.trim="form.linkUrl" placeholder="/product/17" /></label>
        <div class="ad-form-actions">
          <span class="muted">{{ formError }}</span>
          <button v-if="editingId" class="mini" @click="cancelForm">取消</button>
          <button class="mini" :disabled="saving" @click="save">{{ saving ? '保存中…' : (editingId ? '保存修改' : '保存') }}</button>
        </div>
      </div>

      <div v-if="loading" class="ad-empty">加载中…</div>
      <div v-else-if="!list.length" class="ad-empty">还没有轮播图</div>
      <table v-else class="ad-table">
        <thead><tr><th>ID</th><th>标题</th><th>图片</th><th>排序</th><th>状态</th><th>操作</th></tr></thead>
        <tbody>
          <tr v-for="b in list" :key="b.id">
            <td class="mono">{{ b.id }}</td>
            <td>{{ b.title || '—' }}</td>
            <td class="thumb-cell"><img :src="b.imageUrl" alt="" @error="(e) => (e.target.style.opacity = 0.2)" /></td>
            <td>{{ b.sort }}</td>
            <td>
              <span class="pill" :class="b.status === 'active' ? 'done' : 'muted'">
                {{ b.status === 'active' ? '启用' : '停用' }}
              </span>
            </td>
            <td class="ops">
              <button class="mini" @click="startEdit(b)">编辑</button>
              <button v-if="b.status === 'active'" class="mini danger" @click="toggle(b, false)">停用</button>
              <button v-else class="mini" @click="toggle(b, true)">启用</button>
              <button class="mini danger" @click="remove(b)">删除</button>
            </td>
          </tr>
        </tbody>
      </table>

      <p class="ad-note">
        新增走 <code>POST /api/admin/banner/add</code>，编辑走 <code>PUT /api/admin/banner/update</code>。
        注意 <code>/api/banner/list</code> 只返回启用中的轮播：停用后刷新页面就看不到了，
        需要后端补后台全量列表才能重新启用。
      </p>
    </div>

    <transition name="fade"><div v-if="toast" class="toast">{{ toast }}</div></transition>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import {
  adminBanners,
  adminAddBanner,
  adminUpdateBanner,
  adminDeleteBanner,
  adminOnShelfBanner,
  adminOffShelfBanner
} from '../api/admin'

const list = ref([])
const loading = ref(true)
const showForm = ref(false)
const editingId = ref(null)
const saving = ref(false)
const formError = ref('')
const toast = ref('')
let t = null

const form = reactive({ title: '', imageUrl: '', linkUrl: '', sort: 0 })

const showToast = (m) => {
  toast.value = m
  clearTimeout(t)
  t = setTimeout(() => (toast.value = ''), 2200)
}

async function load() {
  loading.value = true
  try {
    list.value = (await adminBanners()) || []
  } catch (e) {
    showToast(e.message || '加载失败')
    list.value = []
  } finally {
    loading.value = false
  }
}

function startAdd() {
  if (showForm.value && !editingId.value) {
    showForm.value = false
    return
  }
  editingId.value = null
  formError.value = ''
  Object.assign(form, { title: '', imageUrl: '', linkUrl: '', sort: 0 })
  showForm.value = true
}

function startEdit(b) {
  editingId.value = b.id
  formError.value = ''
  Object.assign(form, {
    title: b.title || '',
    imageUrl: b.imageUrl || '',
    linkUrl: b.linkUrl || '',
    sort: Number(b.sort) || 0
  })
  showForm.value = true
}

function cancelForm() {
  showForm.value = false
  editingId.value = null
  formError.value = ''
}

async function save() {
  formError.value = ''
  if (!form.imageUrl) {
    formError.value = '图片地址必填'
    return
  }
  saving.value = true
  try {
    const payload = {
      title: form.title,
      imageUrl: form.imageUrl,
      linkUrl: form.linkUrl,
      sort: Number(form.sort) || 0
    }
    if (editingId.value) {
      await adminUpdateBanner(editingId.value, payload)
      showToast('已更新')
    } else {
      await adminAddBanner({ ...payload, status: 'active' })
      showToast('已新增')
    }
    cancelForm()
    await load()
  } catch (e) {
    formError.value = e.message || '保存失败'
  } finally {
    saving.value = false
  }
}

async function toggle(b, on) {
  try {
    if (on) await adminOnShelfBanner(b.id)
    else await adminOffShelfBanner(b.id)
    b.status = on ? 'active' : 'inactive'
    showToast(on ? '已启用' : '已停用')
  } catch (e) {
    showToast(e.message || '操作失败')
  }
}

async function remove(b) {
  try {
    await adminDeleteBanner(b.id)
    list.value = list.value.filter((x) => x.id !== b.id)
    showToast('已删除')
  } catch (e) {
    showToast(e.message || '删除失败')
  }
}

onMounted(load)
</script>
