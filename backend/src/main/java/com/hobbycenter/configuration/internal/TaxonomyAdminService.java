package com.hobbycenter.configuration.internal;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;

/** Categorías (árbol) y tags de cada hobby. */
@Service
@Transactional
class TaxonomyAdminService {

	private static final UUID NONE = new UUID(0, 0);

	private final HobbyRepository hobbies;

	private final CategoryRepository categories;

	private final TagRepository tags;

	private final Clock clock;

	TaxonomyAdminService(HobbyRepository hobbies, CategoryRepository categories, TagRepository tags, Clock clock) {
		this.hobbies = hobbies;
		this.categories = categories;
		this.tags = tags;
		this.clock = clock;
	}

	record CategoryData(UUID parentId, String slug, Map<String, String> name, int sortOrder) {
	}

	@Transactional(readOnly = true)
	List<Category> categories(UUID hobbyId) {
		requireHobby(hobbyId);
		return categories.findByHobby(hobbyId);
	}

	Category createCategory(UUID hobbyId, CategoryData data) {
		requireHobby(hobbyId);
		Category category = new Category(hobbyId);
		apply(category, data, NONE);
		return categories.save(category);
	}

	Category updateCategory(UUID id, CategoryData data) {
		Category category = category(id);
		apply(category, data, id);
		return category;
	}

	void deleteCategory(UUID id) {
		Category category = category(id);
		if (categories.hasChildren(id)) {
			throw ApiException.unprocessable("category-has-children", "Delete or move the subcategories first");
		}
		category.markDeleted(clock.instant());
	}

	private Category category(UUID id) {
		return categories.findLive(id).orElseThrow(() -> ApiException.notFound("Category"));
	}

	private void apply(Category category, CategoryData data, UUID self) {
		String slug = data.slug() == null ? null : data.slug().trim();
		if (slug == null || !HobbyAdminService.SLUG.matcher(slug).matches()) {
			throw ApiException.badRequest("validation", "slug must be lowercase letters, numbers and dashes");
		}
		if (categories.slugTaken(category.getHobbyId(), slug, self)) {
			throw ApiException.conflict("slug-taken", "A category with that slug already exists");
		}
		UUID parentId = data.parentId();
		if (parentId != null) {
			Category parent = category(parentId);
			if (!parent.getHobbyId().equals(category.getHobbyId())) {
				throw ApiException.badRequest("validation", "parent belongs to another hobby");
			}
			// Evita ciclos: el padre no puede ser la propia categoría ni un descendiente suyo.
			UUID cursor = parentId;
			while (cursor != null) {
				if (cursor.equals(self)) {
					throw ApiException.badRequest("validation", "a category cannot be its own ancestor");
				}
				cursor = category(cursor).getParentId();
			}
		}
		category.update(parentId, slug, I18n.validate("name", data.name(), true), data.sortOrder());
	}

	@Transactional(readOnly = true)
	List<Tag> tags(UUID hobbyId) {
		requireHobby(hobbyId);
		return tags.findByHobby(hobbyId);
	}

	Tag createTag(UUID hobbyId, String slug, Map<String, String> name) {
		requireHobby(hobbyId);
		String clean = slug == null ? null : slug.trim();
		if (clean == null || !HobbyAdminService.SLUG.matcher(clean).matches()) {
			throw ApiException.badRequest("validation", "slug must be lowercase letters, numbers and dashes");
		}
		if (tags.slugTaken(hobbyId, clean)) {
			throw ApiException.conflict("slug-taken", "A tag with that slug already exists");
		}
		return tags.save(new Tag(hobbyId, clean, I18n.validate("name", name, true)));
	}

	void deleteTag(UUID id) {
		tags.delete(tags.findById(id).orElseThrow(() -> ApiException.notFound("Tag")));
	}

	private void requireHobby(UUID hobbyId) {
		hobbies.findLive(hobbyId).orElseThrow(() -> ApiException.notFound("Hobby"));
	}

}
