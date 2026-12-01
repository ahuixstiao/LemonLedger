<template>
  <span class="cat-tag" :class="`cat-tag--${tone}`">{{ name }}</span>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  name: { type: String, default: '' },
  // 传了就优先用工种 id 取色，保证改名后颜色也不跳
  id: { type: [Number, String], default: null }
})

// 字典里现有的工种各自固定一个颜色，保证同屏不撞色；
// 以后新加的工种按名字散列到剩下的色号里。
const KNOWN_TONES = {
  小花: 0,
  大花: 1,
  中花: 2,
  特大花: 3,
  裤页: 4,
  裤头: 5,
  牛仔衣: 6,
  短裤页: 7,
  机头: 8,
  前袋: 9,
  后袋: 10,
  '前袋+后袋': 11,
  '机头+后袋': 12,
  '裤页+后袋': 13,
  '裤页+前袋': 14
}

const TONE_COUNT = 15

const hash = value => {
  const text = String(value ?? '')
  let h = 0
  for (let i = 0; i < text.length; i += 1) {
    h = (h * 31 + text.charCodeAt(i)) % 100000007
  }
  return h
}

const tone = computed(() => {
  if (props.name && props.name in KNOWN_TONES) {
    return KNOWN_TONES[props.name]
  }
  const key = props.name || `#${props.id}`
  return hash(key) % TONE_COUNT
})
</script>

<style scoped>
.cat-tag {
  display: inline-block;
  max-width: 100%;
  padding: 1px 8px;
  border-radius: 6px;
  font-size: 12px;
  line-height: 18px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  border: 1px solid transparent;
}

.cat-tag--0 {
  background: #eaeff4;
  border-color: #d5dfea;
  color: #385778;
}

.cat-tag--1 {
  background: #fdf1e6;
  border-color: #fce4cc;
  color: #ae661f;
}

.cat-tag--2 {
  background: #fbebeb;
  border-color: #f8d7d7;
  color: #a23f40;
}

.cat-tag--3 {
  background: #eff6f6;
  border-color: #deeeed;
  color: #558480;
}

.cat-tag--4 {
  background: #ebf4ea;
  border-color: #d7e8d5;
  color: #407439;
}

.cat-tag--5 {
  background: #fdf9e9;
  border-color: #fbf2d3;
  color: #ab9134;
}

.cat-tag--6 {
  background: #f6eff4;
  border-color: #ecdfe8;
  color: #7f5874;
}

.cat-tag--7 {
  background: #fff3f4;
  border-color: #ffe7ea;
  color: #b87178;
}

.cat-tag--8 {
  background: #f3eeec;
  border-color: #e7ded9;
  color: #705444;
}

.cat-tag--9 {
  background: #eff2f4;
  border-color: #dfe4e8;
  color: #596774;
}

.cat-tag--10 {
  background: #f0f7f6;
  border-color: #e2efed;
  color: #608783;
}

.cat-tag--11 {
  background: #faeef2;
  border-color: #f4dde6;
  color: #98526b;
}

.cat-tag--12 {
  background: #f4f9fc;
  border-color: #e8f3f9;
  color: #7392a7;
}

.cat-tag--13 {
  background: #f1f9ef;
  border-color: #e3f4e0;
  color: #65965a;
}

.cat-tag--14 {
  background: #fff7ef;
  border-color: #ffefe0;
  color: #b8895a;
}
</style>
