<script lang="ts">
	// Person: photo, name, life data and biography, titles from the library.
	import { app } from '#lib/app.svelte.ts';
	import Page from '#lib/components/Page.svelte';
	import PosterGrid from '#lib/components/PosterGrid.svelte';
	import { initials, t } from '@kinovna/core';

	let { data } = $props();

	let person = $derived(data.person);
	let photo = $derived(app.image(person.image, 400));
	let titles = $derived(person.credits.map((c) => c.item));
	let life = $derived(
		[
			person.birthday ? `${t('people.born')}: ${new Date(person.birthday).toLocaleDateString()}` : null,
			person.place_of_birth,
			person.deathday ? `${t('people.died')}: ${new Date(person.deathday).toLocaleDateString()}` : null
		].filter(Boolean)
	);
</script>

<Page>
	<section class="header" data-scroll-anchor>
		<div class="photo">{#if photo}<img src={photo} alt="" />{:else}{initials(person.name)}{/if}</div>
		<div class="text">
			<h1>{person.name}</h1>
			{#if life.length}<p class="life">{life.join(' · ')}</p>{/if}
			{#if person.biography}<p class="bio clamp" style:--lines={6}>{person.biography}</p>{/if}
			<p class="count">{t('people.titles', { count: titles.length })}</p>
		</div>
	</section>
	{#if titles.length}
		<PosterGrid items={titles} keyPrefix="person" />
	{:else}
		<p class="empty">{t('people.noTitles')}</p>
	{/if}
</Page>

<style>
	.header {
		display: flex;
		padding: 40px var(--content-x) 0;
	}
	.photo {
		flex: none;
		width: 260px;
		height: 360px;
		margin-right: 56px;
		border-radius: var(--radius);
		overflow: hidden;
		background: var(--color-surface-3);
		display: flex;
		align-items: center;
		justify-content: center;
		font-size: 80px;
		font-weight: 800;
		color: var(--color-muted);
	}
	img {
		width: 100%;
		height: 100%;
		object-fit: cover;
	}
	h1 {
		font-size: 64px;
		font-weight: 800;
	}
	.life,
	.count {
		color: var(--color-muted);
		margin-top: 12px;
	}
	.bio {
		margin-top: 20px;
		max-width: 1150px;
	}
	.empty {
		margin: 40px var(--content-x);
		color: var(--color-muted);
	}
</style>
