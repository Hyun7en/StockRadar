// 모델별 상품 목록 (기존 rxt3050.js / rxt3060Ti.js / rxt4060Ti.js 통합)
document.addEventListener('DOMContentLoaded', function () {
    const page = document.getElementById('product-page');
    const slug = page ? page.dataset.modelSlug : null;
    if (!slug) {
        return;
    }

    function formatWon(price) {
        return '₩' + Number(price).toLocaleString('ko-KR');
    }

    function fetchProducts() {
        fetch(`/api/v1/products?model=${encodeURIComponent(slug)}`)
            .then(response => response.json().then(body => ({ ok: response.ok, body })))
            .then(({ ok, body }) => {
                if (!ok || !body.success) {
                    throw new Error(body.message || '제품 정보를 불러올 수 없습니다.');
                }
                displayProducts(body.data || []);
            })
            .catch(error => {
                console.error('데이터 가져오기 오류:', error);
                showMessage(error.message || '제품 정보를 불러오는 중 오류가 발생했습니다.', true);
            });
    }

    function displayProducts(products) {
        const tableBody = document.querySelector('.product-list table tbody');
        tableBody.innerHTML = '';
        document.getElementById('product-count').textContent = products.length;

        // 재고 있는 상품 중 최저가
        const lowestContainer = document.querySelector('.lowest.price');
        const inStockWithPrice = products.filter(p => p.availability > 0 && p.price > 0);
        if (inStockWithPrice.length > 0) {
            const lowest = inStockWithPrice.reduce((a, b) => (a.price <= b.price ? a : b));
            lowestContainer.innerHTML = '';
            const info = document.createElement('div');
            info.className = 'lowest-price-info';
            info.innerHTML = '<h4>재고 있는 상품 중 최저가</h4><h2 class="price-value"><strong></strong> <span class="product-name"></span></h2>';
            info.querySelector('strong').textContent = formatWon(lowest.price);
            const link = document.createElement('a');
            link.href = lowest.productUrl;
            link.target = '_blank';
            link.rel = 'noopener';
            link.textContent = `(${lowest.storeName ? lowest.storeName + ' · ' : ''}${lowest.productName})`;
            info.querySelector('.product-name').appendChild(link);
            lowestContainer.appendChild(info);
        } else {
            lowestContainer.innerHTML = '<div class="no-price-info">재고 있는 상품이 없습니다.</div>';
        }

        if (products.length === 0) {
            showMessage('판매 중인 상품이 없습니다.', false);
            updateRefreshTime();
            return;
        }

        products.forEach(product => {
            const row = document.createElement('tr');

            const storeCell = document.createElement('td');
            storeCell.textContent = product.storeName || '-';
            row.appendChild(storeCell);

            const nameCell = document.createElement('td');
            const nameLink = document.createElement('a');
            nameLink.href = product.productUrl;
            nameLink.target = '_blank';
            nameLink.rel = 'noopener';
            nameLink.textContent = product.productName || '제품명 없음';
            nameCell.appendChild(nameLink);
            row.appendChild(nameCell);

            const inStock = product.availability > 0;
            const statusCell = document.createElement('td');
            statusCell.innerHTML = `<strong style="color: ${inStock ? 'green' : 'red'}">${inStock ? '재고 있음' : '품절'}</strong>`;
            row.appendChild(statusCell);

            const priceCell = document.createElement('td');
            priceCell.innerHTML = product.price > 0
                ? `<strong>${formatWon(product.price)}</strong>`
                : '<span class="text-muted">가격 정보 없음</span>';
            row.appendChild(priceCell);

            const buttonCell = document.createElement('td');
            const button = document.createElement('button');
            button.type = 'button';
            button.className = 'btn btn-md btn-primary btn-ellipse';
            button.innerHTML = '<i class="icon-bell"></i> Track';
            button.addEventListener('click', () => trackProduct(product.productStoreId));
            buttonCell.appendChild(button);
            row.appendChild(buttonCell);

            tableBody.appendChild(row);
        });

        updateRefreshTime();
    }

    function showMessage(message, isError) {
        const tableBody = document.querySelector('.product-list table tbody');
        const row = document.createElement('tr');
        const cell = document.createElement('td');
        cell.colSpan = 4;
        cell.className = 'text-center ' + (isError ? 'text-danger' : 'text-muted');
        cell.textContent = message;
        row.appendChild(cell);
        tableBody.appendChild(row);
    }

    function updateRefreshTime() {
        const refreshInfo = document.querySelector('.refresh-info');
        refreshInfo.textContent = `마지막 업데이트: ${new Date().toLocaleTimeString('ko-KR')} (누르면 새로고침)`;
    }

    fetchProducts();
    document.querySelector('.refresh-info').addEventListener('click', fetchProducts);
});
