<template>
  <div id="mall-admin">
    <main v-if="!session" class="login-page">
      <div class="login-card">
        <div class="login-brand"><i class="el-icon-school"></i> 校服商城</div>
        <h1>商家登录</h1><p class="muted">登录后管理学校、校服和订单。</p>
        <el-form ref="loginForm" :model="login" :rules="loginRules" label-position="top" @submit.native.prevent="signIn">
          <el-form-item label="用户名" prop="username"><el-input v-model.trim="login.username" autocomplete="username" autofocus @keyup.enter.native="signIn" /></el-form-item>
          <el-form-item label="密码" prop="password"><el-input v-model="login.password" type="password" show-password autocomplete="current-password" @keyup.enter.native="signIn" /></el-form-item>
          <el-alert v-if="loginError" :title="loginError" type="error" :closable="false" show-icon class="space-bottom" />
          <el-button type="primary" native-type="submit" :loading="signing" class="full-width">登录</el-button>
        </el-form>
      </div>
    </main>
    <div v-else class="app-shell">
      <aside class="sidebar"><div class="side-brand"><i class="el-icon-school"></i><span>校服商城</span></div><nav aria-label="管理导航"><button v-for="item in menus" :key="item.key" class="nav-item" :class="{active:route.page===item.key}" :aria-current="route.page===item.key?'page':null" @click="selectMenu(item.key)"><i :class="item.icon" aria-hidden="true"></i><span>{{item.label}}</span></button></nav><div class="side-foot">商家管理后台</div></aside>
      <section class="workspace">
        <header class="topbar"><div><strong>商家管理中心</strong><el-tag v-if="paymentMode==='MOCK'" size="small" type="warning">MOCK 模拟支付</el-tag></div><div class="top-user"><span>{{session.user?.name || session.user?.username || '管理员'}}</span><el-button type="text" @click="signOut">退出登录</el-button></div></header>
        <div class="mobile-menu"><label for="admin-mobile-nav">管理页面</label><select id="admin-mobile-nav" :value="route.page" @change="selectMenu($event.target.value)"><option v-for="m in menus" :key="m.key" :value="m.key">{{m.label}}</option></select></div>
        <main ref="main" class="content-scroll">
          <div class="page-path"><button id="admin-back" class="back-icon" :disabled="!history.length" aria-label="返回上一页" @click="back"><i class="el-icon-arrow-left" aria-hidden="true"></i></button><el-breadcrumb separator-class="el-icon-arrow-right"><el-breadcrumb-item>{{currentMenu}}</el-breadcrumb-item><el-breadcrumb-item v-if="route.screen && route.screen!=='schools'">{{route.schoolName || '校服资料'}}</el-breadcrumb-item><el-breadcrumb-item v-if="route.screen==='stock'">尺码与库存</el-breadcrumb-item><el-breadcrumb-item v-if="route.screen==='edit'">{{route.productId?'编辑资料':'新增校服'}}</el-breadcrumb-item></el-breadcrumb></div>
          <el-alert v-if="schoolError" :title="schoolError" type="error" :closable="false" show-icon class="space-bottom"><el-button type="text" @click="loadSchools">重新加载学校</el-button></el-alert>
          <keep-alive><component :is="currentView" :key="route.page" :route="route" :schools="schools" :payment-mode="paymentMode" @navigate="navigate" @route-update="updateRoute" @schools-changed="loadSchools" /></keep-alive>
        </main>
      </section>
    </div>
  </div>
</template>
<script>
import { api, getSession, setSession, copy } from './api'
import Overview from './views/Overview.vue'
import Catalog from './views/Catalog.vue'
import Bundles from './views/Bundles.vue'
import Orders from './views/Orders.vue'
import Aftersales from './views/Aftersales.vue'
import Settings from './views/Settings.vue'
const menus = [ {key:'overview',label:'经营概览',icon:'el-icon-data-line'}, {key:'catalog',label:'校服管理',icon:'el-icon-goods'}, {key:'bundles',label:'套装管理',icon:'el-icon-menu'}, {key:'orders',label:'订单管理',icon:'el-icon-tickets'}, {key:'aftersales',label:'售后管理',icon:'el-icon-refresh-left'}, {key:'settings',label:'店铺设置',icon:'el-icon-setting'} ]
export default {
  components:{Overview,Catalog,Bundles,Orders,Aftersales,Settings},
  data:()=>({session:getSession(),menus,route:{page:'overview'},history:[],lastRoutes:{},schools:[],schoolError:'',login:{username:'',password:''},loginError:'',signing:false,loginRules:{username:[{required:true,message:'请填写用户名',trigger:'blur'}],password:[{required:true,message:'请填写密码',trigger:'blur'}]}}),
  computed:{currentView(){return {overview:'Overview',catalog:'Catalog',bundles:'Bundles',orders:'Orders',aftersales:'Aftersales',settings:'Settings'}[this.route.page]},currentMenu(){return this.menus.find(m=>m.key===this.route.page)?.label},paymentMode(){return this.session?.paymentMode || ''}},
  created(){window.addEventListener('admin:unauthorized',this.expired);if(this.session)this.loadSchools()},
  beforeDestroy(){window.removeEventListener('admin:unauthorized',this.expired)},
  methods:{
    async signIn(){if(this.signing)return;const valid=await this.$refs.loginForm.validate().catch(()=>false);if(!valid)return;this.signing=true;this.loginError='';try{const session=await api.post('/admin/auth/login',this.login);setSession(session);this.session=session;this.login.password='';this.route={page:'overview'};this.history=[];this.lastRoutes={};await this.loadSchools()}catch(e){this.loginError=e.message}finally{this.signing=false}},
    signOut(){setSession(null);this.session=null;this.history=[];this.schools=[];this.lastRoutes={};this.login.password=''},
    expired(){this.signOut();this.loginError='登录已失效，请重新登录。'},
    async loadSchools(){this.schoolError='';try{this.schools=await api.get('/admin/schools')}catch(e){this.schoolError=e.message}},
    updateRoute(values){this.route={...this.route,...values}},
    selectMenu(page){if(page===this.route.page)return;this.navigate(this.lastRoutes[page] || {page,...(page==='catalog'?{screen:'schools'}:{})})},
    navigate(next){const target=copy(next);if(JSON.stringify(target)===JSON.stringify(this.route))return;const old={...copy(this.route),scrollTop:this.$refs.main?.scrollTop || 0};this.history.push(old);if(this.history.length>60)this.history.shift();this.$set(this.lastRoutes,this.route.page,copy(this.route));this.route=target;this.$nextTick(()=>{if(this.$refs.main)this.$refs.main.scrollTop=0})},
    back(){const previous=this.history.pop();if(!previous)return;this.$set(this.lastRoutes,this.route.page,copy(this.route));const scrollTop=previous.scrollTop || 0;delete previous.scrollTop;this.route=previous;this.$nextTick(()=>{if(this.$refs.main)this.$refs.main.scrollTop=scrollTop})}
  }
}
</script>
