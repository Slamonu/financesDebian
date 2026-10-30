/*
 * Cascading category picker: a button that opens a two-column menu
 * (main categories on the left, their subcategories on the right) with a search box.
 * It keeps its value in a hidden input, so it can be read like a normal form field.
 */
(function () {
    const i18n = window.financeI18n || {locale: "en", messages: {}};
    const messages = i18n.messages || {};
    let openPicker = null;

    document.addEventListener("mousedown", event => {
        if (openPicker && !openPicker.root.contains(event.target)) {
            openPicker.close(false);
        }
    });
    window.addEventListener("resize", () => openPicker && openPicker.close(false));
    document.addEventListener("scroll", event => {
        if (openPicker && !openPicker.menu.contains(event.target)) {
            openPicker.close(false);
        }
    }, true);

    function create(options) {
        const settings = Object.assign({
            categories: [],
            value: "",
            name: "",
            dataset: {},
            placeholder: t("categoryPickerPlaceholder", "Select a category"),
            allowAll: false,
            allLabel: t("categoryPickerAll", "All categories"),
            ariaLabel: t("categoryPickerPlaceholder", "Select a category"),
            compact: false,
            onChange: null
        }, options || {});

        let tree = buildTree(settings.categories);
        let value = settings.value == null ? "" : String(settings.value);
        let activeRootId = null;

        const root = document.createElement("div");
        root.className = "category-picker" + (settings.compact ? " is-compact" : "");

        const hidden = document.createElement("input");
        hidden.type = "hidden";
        if (settings.name) {
            hidden.name = settings.name;
        }
        Object.entries(settings.dataset).forEach(([key, data]) => {
            hidden.dataset[key] = data;
        });

        const toggle = document.createElement("button");
        toggle.type = "button";
        toggle.className = "category-picker-toggle";
        toggle.setAttribute("aria-haspopup", "menu");
        toggle.setAttribute("aria-expanded", "false");
        toggle.setAttribute("aria-label", settings.ariaLabel);
        toggle.innerHTML = `<span class="category-picker-label"></span><span class="category-picker-caret" aria-hidden="true">&#9662;</span>`;

        const menu = document.createElement("div");
        menu.className = "category-picker-menu";
        menu.hidden = true;

        root.append(hidden, toggle, menu);

        const picker = {
            root,
            menu,
            element: root,
            getValue: () => value,
            setValue(newValue) {
                value = newValue == null ? "" : String(newValue);
                syncValue();
            },
            setCategories(categories) {
                tree = buildTree(categories);
                if (value && !tree.byId.has(value)) {
                    value = "";
                }
                syncValue();
            },
            close(focusToggle) {
                menu.hidden = true;
                toggle.setAttribute("aria-expanded", "false");
                root.classList.remove("is-open");
                if (openPicker === picker) {
                    openPicker = null;
                }
                if (focusToggle) {
                    toggle.focus();
                }
            }
        };

        toggle.addEventListener("click", () => (menu.hidden ? open() : picker.close(true)));
        toggle.addEventListener("keydown", event => {
            if (event.key === "ArrowDown" && menu.hidden) {
                event.preventDefault();
                open();
            }
        });
        menu.addEventListener("keydown", handleMenuKeydown);

        syncValue();
        return picker;

        function open() {
            if (openPicker && openPicker !== picker) {
                openPicker.close(false);
            }
            const selected = tree.byId.get(value);
            activeRootId = selected ? String(selected.parentCategoryId || selected.id) : (tree.roots[0] ? String(tree.roots[0].id) : null);
            renderMenu("");
            menu.hidden = false;
            toggle.setAttribute("aria-expanded", "true");
            root.classList.add("is-open");
            openPicker = picker;
            positionMenu();
            const search = menu.querySelector(".category-picker-search");
            if (search) {
                search.focus();
            }
        }

        function positionMenu() {
            const rect = toggle.getBoundingClientRect();
            const menuWidth = Math.min(560, window.innerWidth - 16);
            menu.style.width = `${menuWidth}px`;
            const left = Math.max(8, Math.min(rect.left, window.innerWidth - menuWidth - 8));
            menu.style.left = `${left}px`;
            const spaceBelow = window.innerHeight - rect.bottom;
            const menuHeight = Math.min(menu.scrollHeight, 380);
            if (spaceBelow < menuHeight + 12 && rect.top > spaceBelow) {
                menu.style.top = "";
                menu.style.bottom = `${window.innerHeight - rect.top + 4}px`;
            } else {
                menu.style.bottom = "";
                menu.style.top = `${rect.bottom + 4}px`;
            }
        }

        function renderMenu(query) {
            const normalizedQuery = normalize(query);
            menu.innerHTML = `
                <input class="category-picker-search" type="search" placeholder="${escapeHtml(t("categoryPickerSearch", "Search categories"))}" value="${escapeHtml(query)}" aria-label="${escapeHtml(t("categoryPickerSearch", "Search categories"))}">
                <div class="category-picker-body"></div>
            `;
            const body = menu.querySelector(".category-picker-body");
            if (normalizedQuery) {
                body.appendChild(renderResults(normalizedQuery));
            } else {
                body.appendChild(renderColumns());
            }
            const search = menu.querySelector(".category-picker-search");
            search.addEventListener("input", () => {
                const position = search.selectionStart;
                renderMenu(search.value);
                const newSearch = menu.querySelector(".category-picker-search");
                newSearch.focus();
                newSearch.setSelectionRange(position, position);
            });
        }

        function renderColumns() {
            const columns = document.createElement("div");
            columns.className = "category-picker-columns";

            const rootList = document.createElement("ul");
            rootList.className = "category-picker-list category-picker-roots";
            rootList.setAttribute("role", "menu");
            if (settings.allowAll) {
                rootList.appendChild(optionItem("", settings.allLabel, {selected: value === ""}));
            }
            tree.roots.forEach(category => {
                const id = String(category.id);
                const hasChildren = category.children.length > 0;
                const item = optionItem(id, category.name, {
                    selected: value === id || (tree.byId.get(value) && String(tree.byId.get(value).parentCategoryId) === id),
                    active: hasChildren && activeRootId === id,
                    hasChildren
                });
                const button = item.querySelector("button");
                if (hasChildren) {
                    button.addEventListener("mouseenter", () => showChildren(id, false));
                    button.addEventListener("focus", () => showChildren(id, false));
                }
                rootList.appendChild(item);
            });

            const childList = document.createElement("ul");
            childList.className = "category-picker-list category-picker-children";
            childList.setAttribute("role", "menu");

            columns.append(rootList, childList);
            fillChildren(childList);
            return columns;
        }

        function fillChildren(childList) {
            childList.replaceChildren();
            const activeRoot = activeRootId ? tree.byId.get(activeRootId) : null;
            if (!activeRoot || !activeRoot.children.length) {
                const empty = document.createElement("li");
                empty.className = "category-picker-hint";
                empty.textContent = t("categoryPickerChooseMain", "Choose a main category");
                childList.appendChild(empty);
                return;
            }
            const rootLabel = settings.allowAll
                    ? t("categoryPickerAllOf", "All of {name}").replace("{name}", activeRoot.name)
                    : t("categoryPickerMainOption", "{name} (main category)").replace("{name}", activeRoot.name);
            childList.appendChild(optionItem(String(activeRoot.id), rootLabel, {selected: value === String(activeRoot.id), muted: true}));
            activeRoot.children.forEach(child => {
                childList.appendChild(optionItem(String(child.id), child.name, {selected: value === String(child.id)}));
            });
        }

        function showChildren(rootId, focusFirst) {
            if (activeRootId !== rootId) {
                activeRootId = rootId;
                menu.querySelectorAll(".category-picker-roots button").forEach(button => {
                    button.classList.toggle("is-active", button.dataset.value === rootId && button.dataset.hasChildren === "true");
                });
                const childList = menu.querySelector(".category-picker-children");
                if (childList) {
                    fillChildren(childList);
                }
            }
            if (focusFirst) {
                const first = menu.querySelector(".category-picker-children button");
                if (first) {
                    first.focus();
                }
            }
        }

        function renderResults(normalizedQuery) {
            const list = document.createElement("ul");
            list.className = "category-picker-list category-picker-results";
            list.setAttribute("role", "menu");
            const matches = tree.all.filter(category => normalize(pathOf(category)).includes(normalizedQuery));
            if (!matches.length) {
                const empty = document.createElement("li");
                empty.className = "category-picker-hint";
                empty.textContent = t("categoryPickerNoResults", "No categories found");
                list.appendChild(empty);
                return list;
            }
            matches.forEach(category => {
                list.appendChild(optionItem(String(category.id), pathOf(category), {selected: value === String(category.id)}));
            });
            return list;
        }

        function optionItem(id, label, state) {
            const item = document.createElement("li");
            item.setAttribute("role", "none");
            const button = document.createElement("button");
            button.type = "button";
            button.setAttribute("role", "menuitem");
            button.dataset.value = id;
            button.dataset.hasChildren = state.hasChildren ? "true" : "false";
            button.className = "category-picker-option"
                    + (state.selected ? " is-selected" : "")
                    + (state.active ? " is-active" : "")
                    + (state.muted ? " is-muted" : "");
            button.innerHTML = `<span>${escapeHtml(label)}</span>${state.hasChildren ? '<span class="category-picker-arrow" aria-hidden="true">&#8250;</span>' : ""}`;
            button.addEventListener("click", () => {
                if (state.hasChildren) {
                    showChildren(id, true);
                    return;
                }
                choose(id);
            });
            item.appendChild(button);
            return item;
        }

        function choose(newValue) {
            const changed = newValue !== value;
            value = newValue;
            syncValue();
            picker.close(true);
            if (changed) {
                hidden.dispatchEvent(new Event("change", {bubbles: true}));
                if (typeof settings.onChange === "function") {
                    settings.onChange(value);
                }
            }
        }

        function handleMenuKeydown(event) {
            const target = event.target;
            if (event.key === "Escape") {
                event.preventDefault();
                picker.close(true);
                return;
            }
            if (target.classList.contains("category-picker-search")) {
                if (event.key === "ArrowDown") {
                    event.preventDefault();
                    const first = menu.querySelector(".category-picker-option");
                    if (first) {
                        first.focus();
                    }
                }
                if (event.key === "Enter") {
                    event.preventDefault();
                    const results = menu.querySelectorAll(".category-picker-results .category-picker-option");
                    if (results.length === 1) {
                        choose(results[0].dataset.value);
                    }
                }
                return;
            }
            if (!target.classList.contains("category-picker-option")) {
                return;
            }
            const list = target.closest(".category-picker-list");
            const buttons = Array.from(list.querySelectorAll(".category-picker-option"));
            const index = buttons.indexOf(target);
            if (event.key === "ArrowDown" || event.key === "ArrowUp") {
                event.preventDefault();
                const next = buttons[index + (event.key === "ArrowDown" ? 1 : -1)];
                if (next) {
                    next.focus();
                } else if (event.key === "ArrowUp") {
                    menu.querySelector(".category-picker-search").focus();
                }
            } else if (event.key === "ArrowRight" && list.classList.contains("category-picker-roots") && target.dataset.hasChildren === "true") {
                event.preventDefault();
                showChildren(target.dataset.value, true);
            } else if (event.key === "ArrowLeft" && list.classList.contains("category-picker-children")) {
                event.preventDefault();
                const activeRoot = menu.querySelector(".category-picker-roots .is-active");
                if (activeRoot) {
                    activeRoot.focus();
                }
            }
        }

        function syncValue() {
            hidden.value = value;
            const category = tree.byId.get(value);
            const label = root.querySelector(".category-picker-label");
            if (category) {
                label.textContent = pathOf(category);
                toggle.title = pathOf(category);
                toggle.classList.remove("is-placeholder");
            } else {
                label.textContent = settings.allowAll ? settings.allLabel : settings.placeholder;
                toggle.title = "";
                toggle.classList.toggle("is-placeholder", !settings.allowAll);
            }
        }

        function pathOf(category) {
            if (category.categoryPath) {
                return category.categoryPath.replace(/\s*\/\s*/g, " › ");
            }
            const parent = category.parentCategoryId ? tree.byId.get(String(category.parentCategoryId)) : null;
            return parent ? `${parent.name} › ${category.name}` : category.name;
        }
    }

    function buildTree(categories) {
        const byId = new Map();
        const all = (Array.isArray(categories) ? categories : [])
                .filter(category => category && category.id != null)
                .map(category => Object.assign({}, category, {children: []}));
        all.forEach(category => byId.set(String(category.id), category));
        const roots = [];
        all.forEach(category => {
            const parent = category.parentCategoryId != null ? byId.get(String(category.parentCategoryId)) : null;
            if (parent) {
                parent.children.push(category);
            } else {
                roots.push(category);
            }
        });
        const byName = (first, second) => String(first.name || "").localeCompare(String(second.name || ""), i18n.locale || "en");
        roots.sort(byName);
        roots.forEach(category => category.children.sort(byName));
        const ordered = [];
        roots.forEach(category => {
            ordered.push(category);
            category.children.forEach(child => ordered.push(child));
        });
        return {byId, roots, all: ordered};
    }

    function normalize(value) {
        return String(value == null ? "" : value)
                .normalize("NFD")
                .replace(/[̀-ͯ]/g, "")
                .toLowerCase()
                .trim();
    }

    function t(key, fallback) {
        return messages[key] || fallback;
    }

    function escapeHtml(value) {
        return String(value == null ? "" : value)
                .replace(/&/g, "&amp;")
                .replace(/</g, "&lt;")
                .replace(/>/g, "&gt;")
                .replace(/"/g, "&quot;")
                .replace(/'/g, "&#039;");
    }

    window.FinanceCategoryPicker = {create, normalize};
})();
