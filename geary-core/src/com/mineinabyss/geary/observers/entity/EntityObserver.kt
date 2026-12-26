package com.mineinabyss.geary.observers.entity

import com.mineinabyss.geary.components.relations.ChildOf
import com.mineinabyss.geary.datatypes.ComponentId
import com.mineinabyss.geary.datatypes.GearyEntity
import com.mineinabyss.geary.datatypes.family.family
import com.mineinabyss.geary.datatypes.toEntityArray
import com.mineinabyss.geary.helpers.componentId
import com.mineinabyss.geary.helpers.entity
import com.mineinabyss.geary.observers.EventToObserversMap
import com.mineinabyss.geary.observers.Observer
import com.mineinabyss.geary.observers.builders.*

private class ObserverOwner(val entity: GearyEntity)

inline fun <reified T : Any> GearyEntity.observe(): ObserverEventsBuilder<ObserverContext> {
    return observe(world.componentId<T>())
}

inline fun <reified T : Any> GearyEntity.observeWithData(): ObserverEventsBuilder<ObserverContextWithData<T>> {
    return observeWithData(world.componentId<T>())
}

/**
 * Attaches an observer to fire on events emitted on this entity and its instances.
 */
fun GearyEntity.attachObserver(observer: Observer) {
    val observerEntity = world.entity {
        // TODO avoid cast
        set(EventToObserversMap(world.records).apply { addObserver(observer) })
        set(ObserverOwner(this@attachObserver))
        addRelation<ChildOf>(this@attachObserver) // Remove entity when original is removed
    }
    //TODO remove when prefabs auto propagate component adds down
    addObserverToInstances(observerEntity)
    addRelation<Observer>(observerEntity)
}

/**
 * Removes an entity observer that was previously attached via [attachObserver]
 */
fun GearyEntity.removeObserver(observer: Observer) = with(world) {
    getRelations<Observer, Any?>().forEach {
        val observerEntity = it.target.toGeary()
        val map = observerEntity.get<EventToObserversMap>()
        if (map != null) {
            map.removeObserver(observer)
            if (map.isEmpty) removeRelation<Observer>(observerEntity)
        }
    }
}

/**
 * Removes every observer attached directly to this entity, along with the copies its instances got.
 * Observers inherited from a prefab are left alone, since they still belong to that prefab.
 * Clearing the entity alone leaves those copies behind, so instances would keep firing the old observers
 */
fun GearyEntity.detachObservers() = with(world) {
    getRelationsByKind(comp.observer).forEach { relation ->
        val observerEntity = relation.target.toGeary()
        if (observerEntity.get<ObserverOwner>()?.entity != this@detachObservers) return@forEach
        queryManager.getEntitiesMatching(family { hasRelation(comp.observer, observerEntity.id) })
            .toEntityArray(world)
            .forEach { it.removeRelation<Observer>(observerEntity) }
        observerEntity.removeEntity()
    }
}

/** Gives existing instances, at any depth, the observers this entity has gained since they extended it */
fun GearyEntity.propagateObservers() = with(world) {
    getRelationsByKind(comp.observer).forEach { addObserverToInstances(it.target.toGeary()) }
}

private fun GearyEntity.addObserverToInstances(observerEntity: GearyEntity) {
    instances.forEach { instance ->
        if (instance.hasRelation<Observer?>(observerEntity)) return@forEach
        instance.addRelation<Observer>(observerEntity)
        instance.addObserverToInstances(observerEntity)
    }
}

fun GearyEntity.observe(vararg events: ComponentId): ObserverEventsBuilder<ObserverContext> {
    return ObserverWithoutData(events.toList(), world, ::attachObserver, ::removeObserver)
}


fun <T : Any> GearyEntity.observeWithData(vararg events: ComponentId): ObserverEventsBuilder<ObserverContextWithData<T>> {
    return ObserverWithData(events.toList(), world, ::attachObserver, ::removeObserver)
}
