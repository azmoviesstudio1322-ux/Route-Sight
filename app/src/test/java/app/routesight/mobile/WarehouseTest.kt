package app.routesight.mobile

import org.junit.Assert.*
import org.junit.Test

class WarehouseTest {
    @Test fun pairedExercisesChangeTheVerifiedAnswer() {
        for(seed in 0..30) for(family in 0..2) {
            val original=RouteExercise(seed,false,family)
            val changed=RouteExercise(seed,true,family)
            assertNotEquals(original.answer(),changed.answer())
            assertEquals(when(family){0->"yes";1->(original.width-1).toString();else->"0"},original.answer())
            if(family==2) assertEquals("2",changed.answer())
        }
    }
    @Test fun centralDetourMatchesWebReference() {
        val j=Warehouse.jobs.first()
        assertEquals(12,Warehouse.route(Warehouse.dock,j.pick,null).size-1)
        val closed=Cell(6,4)
        assertEquals(20,Warehouse.route(Warehouse.dock,j.pick,closed).size-1)
        assertEquals(165.0, Warehouse.jobs.sumOf {
            (Warehouse.route(Warehouse.dock,it.pick,closed).size-Warehouse.route(Warehouse.dock,it.pick,null).size)*2.5*it.trips
        },0.001)
    }
    @Test fun confirmationsFollowAssignedLocations() {
        val j=Warehouse.jobs.first()
        assertNull(Warehouse.confirm(j,0," m05 ",null))
        assertNotNull(Warehouse.confirm(j,0,"I05",null))
        assertNull(Warehouse.confirm(j,1,"I05",null))
        assertNull(Warehouse.confirm(j,2,"E09",null))
        assertNotNull(Warehouse.confirm(j,3,"E09",null))
        assertNull(Warehouse.parse("B02"))
    }
    @Test fun isolatedPickupIsBlocked() {
        val j=Warehouse.jobs[3]
        assertTrue(Warehouse.route(Warehouse.dock,j.pick,Cell(11,2)).isEmpty())
        assertNotNull(Warehouse.confirm(j,0,j.pick.code,Cell(11,2)))
    }
}
