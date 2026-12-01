<script lang="ts">
	import Library from '#lib/components/Library.svelte';
	import { t } from '@kinovna/core';

	let { data } = $props();
</script>

<Library kind="series" sort={data.sort.sort} descending={data.sort.descending} title={t('nav.series')} first={data.first} />
