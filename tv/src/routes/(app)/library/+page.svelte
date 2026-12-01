<script lang="ts">
	import Library from '#lib/components/Library.svelte';
	import { t } from '@kinovna/core';

	let { data } = $props();

	let title = $derived(data.kind === 'movie' ? t('nav.movies') : data.kind === 'series' ? t('nav.series') : t('nav.library'));
</script>

<!-- a new kind or sort in the URL starts over with fresh filters -->
{#key `${data.kind}:${data.sort}`}
	<Library kind={data.kind} sort={data.sort} descending={data.descending} {title} first={data.first} />
{/key}
