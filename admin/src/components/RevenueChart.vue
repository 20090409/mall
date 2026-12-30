<template>
  <div ref="host" class="revenue-chart" @mousemove="hover" @mouseleave="hoverIndex=null" @click="pin">
    <svg v-if="width>100 && days.length" :viewBox="`0 0 ${width} 275`" width="100%" height="275" role="img" :aria-label="`每日营业额趋势，${days[0].date}至${days[days.length-1].date}，金额单位元`">
      <text x="64" y="16" class="axis-title">营业额（元）</text>
      <g v-for="tick in ticks" :key="tick"><line x1="64" :x2="width-20" :y1="y(tick)" :y2="y(tick)" class="grid"/><text x="54" :y="y(tick)+4" text-anchor="end">{{tick.toLocaleString('zh-CN',{maximumFractionDigits:1})}}</text></g>
      <path :d="line" class="trend-line" />
      <circle v-for="(day,i) in days" :key="day.date" :cx="x(i)" :cy="y(Number(day.amount))" :r="days.length<10?3.5:2" class="point" />
      <g v-for="i in tickIndices" :key="'x'+i"><text :x="x(i)" y="250" :text-anchor="i===0?'start':i===days.length-1?'end':'middle'">{{days[i].date.slice(5).replace('-','/')}}</text></g><text :x="width-20" y="271" text-anchor="end">日期</text>
      <g v-if="activeIndex>=0"><line :x1="x(activeIndex)" :x2="x(activeIndex)" y1="30" y2="222" class="guide"/><circle :cx="x(activeIndex)" :cy="y(Number(days[activeIndex].amount))" r="5" class="selected-point"/><text :x="x(activeIndex)" :y="Math.max(29,y(Number(days[activeIndex].amount))-12)" :text-anchor="activeIndex<days.length/3?'start':activeIndex>days.length*2/3?'end':'middle'" class="value">{{money(days[activeIndex].amount)}}</text></g>
    </svg>
    <div v-if="hoverIndex!=null" class="chart-tooltip">{{days[hoverIndex].date}} · {{money(days[hoverIndex].amount)}} · {{days[hoverIndex].orderCount}} 笔支付</div>
  </div>
</template>
<script>
import { money } from '../api'
export default {
 props:{days:{type:Array,default:()=>[]},selectedDate:String},data:()=>({width:600,hoverIndex:null,observer:null}),
 computed:{maximum(){return Math.max(1,...this.days.map(d=>Number(d.amount)||0))*1.18},ticks(){return [0,1,2,3,4].map(i=>this.maximum*i/4)},tickIndices(){const count=this.width<500?3:5;return this.days.length<=count?this.days.map((_,i)=>i):[...new Set(Array.from({length:count},(_,i)=>Math.round(i*(this.days.length-1)/(count-1))))]},line(){return this.days.map((d,i)=>(i?'L':'M')+this.x(i)+','+this.y(Number(d.amount))).join(' ')},activeIndex(){return this.hoverIndex!=null?this.hoverIndex:this.days.findIndex(d=>d.date===this.selectedDate)}},
 mounted(){this.measure();this.observer=new ResizeObserver(this.measure);this.observer.observe(this.$refs.host)},beforeDestroy(){this.observer?.disconnect()},
 methods:{money,measure(){this.width=Math.floor(this.$refs.host?.clientWidth||600)},x(i){return this.days.length===1?(64+this.width-20)/2:69+(this.width-94)*i/(this.days.length-1)},y(value){return 218-184*(value/this.maximum)},hover(e){if(!this.days.length||e.target.closest('.chart-tooltip'))return;const left=this.$refs.host.getBoundingClientRect().left,ratio=Math.max(0,Math.min(1,(e.clientX-left-69)/Math.max(1,this.width-94)));this.hoverIndex=Math.round(ratio*(this.days.length-1))},pin(){if(this.hoverIndex!=null)this.$emit('select',this.days[this.hoverIndex].date)}}
}
</script>
<style scoped>
.revenue-chart{position:relative;min-width:0;width:100%;height:280px}.revenue-chart svg{display:block;overflow:visible}.revenue-chart text{font-size:12px;fill:var(--a-sub);font-variant-numeric:tabular-nums}.grid{stroke:var(--a-line);stroke-width:1}.trend-line{fill:none;stroke:var(--a-link);stroke-width:2.5;stroke-linecap:round;stroke-linejoin:round}.point{fill:var(--a-link)}.guide{stroke:var(--a-input);stroke-width:1;stroke-dasharray:3 3}.selected-point{fill:var(--a-panel);stroke:var(--a-link);stroke-width:2}.revenue-chart .value{fill:var(--a-text)}.chart-tooltip{position:absolute;top:7px;right:5px;max-width:100%;background:var(--a-text);color:var(--a-panel);font-size:12px;padding:7px 10px;border-radius:4px;pointer-events:none}.axis-title{font-weight:500}
</style>
