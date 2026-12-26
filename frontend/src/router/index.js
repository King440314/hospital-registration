import { createRouter, createWebHistory } from 'vue-router'
import ScheduleList from '../views/ScheduleList.vue'
import Booking from '../views/Booking.vue'
import MyRegistrations from '../views/MyRegistrations.vue'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', redirect: '/schedules' },
    { path: '/schedules', name: 'schedules', component: ScheduleList },
    { path: '/booking/:scheduleId', name: 'booking', component: Booking },
    { path: '/my', name: 'my', component: MyRegistrations }
  ]
})

export default router
