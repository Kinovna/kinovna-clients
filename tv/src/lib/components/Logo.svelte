<script lang="ts">
	import { t } from '@kinovna/core';
</script>

<span class="logo">
	<svg viewBox="0 0 32 32" aria-hidden="true">
		<rect width="32" height="32" rx="8" fill="var(--color-surface-2)" />
		<path
			d="M9 8v16M9 16l9-8M12.5 13.5 21 24"
			stroke="var(--color-accent)"
			stroke-width="3"
			stroke-linecap="round"
			stroke-linejoin="round"
			fill="none"
		/>
	</svg>
	<span class="name">{t('app.name')}</span>
</span>

<style>
	.logo {
		display: inline-flex;
		align-items: center;
	}
	svg {
		width: 72px;
		height: 72px;
		margin-right: 20px;
	}
	.name {
		font-size: 48px;
		font-weight: 800;
		letter-spacing: -0.02em;
	}
</style>
