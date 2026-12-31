import { createApp } from 'vue';
import './styles/tokens.css';
import './styles/base.css';
import { applyThemeAttributes } from './stores/theme';
import App from './App.vue';

applyThemeAttributes();
createApp(App).mount('#app');
